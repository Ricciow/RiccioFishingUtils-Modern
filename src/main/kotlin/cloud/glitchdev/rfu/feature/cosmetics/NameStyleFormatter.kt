package cloud.glitchdev.rfu.feature.cosmetics

import cloud.glitchdev.rfu.config.categories.OtherSettings
import cloud.glitchdev.rfu.constants.text.EmojiData
import cloud.glitchdev.rfu.model.cosmetics.CosmeticEmojis
import cloud.glitchdev.rfu.model.cosmetics.CosmeticPartFlags
import cloud.glitchdev.rfu.model.cosmetics.CosmeticPartStyle
import cloud.glitchdev.rfu.model.cosmetics.NameStyle
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.FontDescription
import net.minecraft.network.chat.MutableComponent
import net.minecraft.network.chat.Style
import net.minecraft.network.chat.TextColor as McTextColor
import net.minecraft.util.FormattedCharSequence
import net.minecraft.util.FormattedCharSink
import net.minecraft.util.StringDecomposer

object NameStyleFormatter {
    private const val MAX_USERNAME_LENGTH = 16

    internal data class StyledCodePoint(val codePoint: Int, val text: String, val style: Style)

    internal data class StyledSegment(
        val range: IntRange,
        val bold: Boolean,
        val italic: Boolean
    )

    internal data class CustomPartGroup(
        val segments: List<StyledSegment>,
        val partStyle: CosmeticPartStyle
    )

    internal data class StyledMatch(
        val segments: List<StyledSegment>,
        val customGroups: List<CustomPartGroup>,
        val nameRange: IntRange,
        val style: NameStyle,
        val isMention: Boolean = false
    )

    class PreparedComponent internal constructor(
        private val chars: List<StyledCodePoint>,
        private val matches: List<StyledMatch>,
        val isAnimated: Boolean
    ) {
        fun render(timeMs: Long): Component = rebuildComponent(chars, matches, timeMs)
    }

    class PreparedCharSequence internal constructor(
        private val chars: List<StyledCodePoint>,
        private val matches: List<StyledMatch>,
        val isAnimated: Boolean
    ) {
        fun render(timeMs: Long): FormattedCharSequence = rebuildCharSequence(chars, matches, timeMs)
    }

    data class PreviewParts(
        val beforeLevel: Component,
        val levelTag: String?,
        val levelOriginal: Component,
        val betweenLevelAndPrefixEmblem: Component,
        val prefixEmblem: String?,
        val prefixEmblemOriginal: Component,
        val betweenPrefixEmblemAndRank: Component,
        val rankTag: String?,
        val rankOriginal: Component,
        val betweenRankAndName: Component,
        val nameOriginal: Component,
        val betweenNameAndSuffixEmblem: Component,
        val suffixEmblem: String?,
        val suffixEmblemOriginal: Component,
        val suffix: Component
    )

    // Non-emblem Hypixel SkyBlock icons
    private const val NON_EMBLEM_ICONS = "\u2692\u127E\u2672\u2600\u24B7"
    private const val EMBLEM_EXCLUDED_CHARS = "$NON_EMBLEM_ICONS\uE000-\uF8FF\uFFFC"

    // Optional non-level bracketed badges/tags and decorative symbols
    private const val INTERVENING_TAGS_PATTERN =
        """(?:\s+(?:\[(?!\d{1,4}\])[^\]]{1,24}\]|[^\sA-Za-z0-9_\[\]:]+))*"""

    // Trailing non-level bracketed badges/tags immediately before a rank or username.
    private val TRAILING_NON_LEVEL_TAG_REGEX = Regex(
        """(?:\[(?!\d{1,4}\])[^\]]{1,24}\]\s+)+$"""
    )

    // Hypixel rank tag
    private val RANK_PREFIX_REGEX = Regex(
        """(?<![A-Za-z0-9_])(\[(?:VIP\+?|MVP\+{0,2}|YOUTUBE|YT|ADMIN|GM|OWNER|HELPER|MOD|BUILD TEAM|MOJANG|EVENTS|MCP|BETA|PIG\+{1,3}|MINISTER|MAYOR)\])$INTERVENING_TAGS_PATTERN[\s\uFFFC\uE000-\uF8FF]+$""",
        RegexOption.IGNORE_CASE
    )

    // SkyBlock emblem symbol before a rank or username (excluding PUA/object icons)
    private val EMBLEM_BEFORE_REGEX = Regex(
        """(?<=\s|^)([^\s\x00-\x7F$EMBLEM_EXCLUDED_CHARS])(?:\s*[$NON_EMBLEM_ICONS]+)*\s+$"""
    )

    // SkyBlock emblem symbol after a username (excluding PUA/object icons)
    private val EMBLEM_AFTER_REGEX = Regex(
        """^\s+([^\s\x00-\x7F$EMBLEM_EXCLUDED_CHARS])(?=[$NON_EMBLEM_ICONS]*(?:\s|$))"""
    )

    // Hypixel SkyBlock level tag like [563] immediately before emblem/badge/rank/username.
    private val LEVEL_BEFORE_REGEX = Regex(
        """(?<![A-Za-z0-9_])(\[\d{1,4}\])(?:\s+[$NON_EMBLEM_ICONS]+)?\s+$"""
    )

    // Sender portion of a Hypixel chat line, including badges such as [✌]
    private val CHAT_HEADER_REGEX = Regex(
        """^([\uFFFC\uE000-\uF8FF\s]*(?:(?:Party|Guild|Officer|Co-op)\s*>\s*|(?:From|To)\s+)?(?:(?:\[[^\]]{1,24}\]|[^\sA-Za-z0-9_\[\]:]+)\s+)*[\uFFFC\uE000-\uF8FF]*[A-Za-z0-9_]{1,16}[\uFFFC\uE000-\uF8FF]*(?:\s+(?:\[[^\]]{1,24}\]|[^\sA-Za-z0-9_\[\]:]+))*):\s"""
    )

    fun hasPotentialPlayerMatch(
        sequence: FormattedCharSequence,
        stylesByNameLower: Map<String, Pair<String, NameStyle>>
    ): Boolean {
        if (stylesByNameLower.isEmpty()) return false
        val token = StringBuilder(MAX_USERNAME_LENGTH)
        var tokenLen = 0
        var matched = false

        fun flushToken(): Boolean {
            if (tokenLen in 1..MAX_USERNAME_LENGTH && stylesByNameLower.containsKey(token.toString())) {
                matched = true
                return true
            }
            token.setLength(0)
            tokenLen = 0
            return false
        }

        sequence.accept { _, _, codePoint ->
            if (codePoint < 128 && isUsernameChar(codePoint.toChar())) {
                tokenLen++
                if (tokenLen <= MAX_USERNAME_LENGTH) {
                    val ch = codePoint.toChar()
                    token.append(if (ch in 'A'..'Z') (ch.code + 32).toChar() else ch)
                }
            } else if (tokenLen > 0) {
                if (flushToken()) return@accept false
            }
            true
        }
        if (!matched && tokenLen > 0) {
            flushToken()
        }
        return matched
    }

    fun prepareNameTag(
        original: Component,
        playerName: String,
        style: NameStyle
    ): PreparedComponent? {
        if (playerName.isBlank()) return null

        val chars = flatten(original.visualOrderText)
        if (chars.isEmpty()) return null

        val [plainText, offsets] = buildPlainTextAndOffsets(chars)
        val match = findSinglePlayerMatch(chars, plainText, offsets, playerName, style) ?: return null
        return PreparedComponent(chars, listOf(match), style.isAnimated)
    }

    fun applyStyleToNameTag(
        original: Component,
        playerName: String,
        style: NameStyle,
        timeMs: Long
    ): Component = prepareNameTag(original, playerName, style)?.render(timeMs) ?: original

    /**
     * Parses any known cosmetic players appearing inside [original] (used for Tablist entries).
     */
    fun prepareComponent(
        original: Component,
        stylesByNameLower: Map<String, Pair<String, NameStyle>>
    ): PreparedComponent? {
        if (stylesByNameLower.isEmpty()) return null

        val chars = flatten(original.visualOrderText)
        if (chars.isEmpty()) return null

        val [plainText, offsets] = buildPlainTextAndOffsets(chars)
        val matches = findAllPlayerMatches(chars, plainText, offsets, stylesByNameLower, isChatLine = false)
        if (matches.isEmpty()) return null

        return PreparedComponent(chars, matches, matches.any { it.style.isAnimated })
    }

    /**
     * Styles any known cosmetic players appearing inside [original] (used for Tablist entries).
     */
    fun applyStylesToComponent(
        original: Component,
        stylesByNameLower: Map<String, Pair<String, NameStyle>>,
        timeMs: Long
    ): Component = prepareComponent(original, stylesByNameLower)?.render(timeMs) ?: original

    /**
     * Parses any known cosmetic players appearing inside a rendered chat line [FormattedCharSequence],
     * respecting each player's [NameStyle.styleMentions] setting for mentions after the sender's ": " separator.
     */
    fun prepareCharSequence(
        original: FormattedCharSequence,
        stylesByNameLower: Map<String, Pair<String, NameStyle>>
    ): PreparedCharSequence? {
        if (stylesByNameLower.isEmpty()) return null

        val chars = flatten(original)
        if (chars.isEmpty()) return null

        val [plainText, offsets] = buildPlainTextAndOffsets(chars)
        val matches = findAllPlayerMatches(chars, plainText, offsets, stylesByNameLower, isChatLine = true)
        if (matches.isEmpty()) return null

        return PreparedCharSequence(chars, matches, matches.any { it.style.isAnimated })
    }

    /**
     * Styles any known cosmetic players appearing inside a rendered chat line [FormattedCharSequence],
     * respecting each player's [NameStyle.styleMentions] setting for mentions after the sender's ": " separator.
     */
    fun applyStylesToCharSequence(
        original: FormattedCharSequence,
        stylesByNameLower: Map<String, Pair<String, NameStyle>>,
        timeMs: Long
    ): FormattedCharSequence = prepareCharSequence(original, stylesByNameLower)?.render(timeMs) ?: original

    private fun rebuildCharSequence(
        chars: List<StyledCodePoint>,
        matches: List<StyledMatch>,
        timeMs: Long
    ): FormattedCharSequence {
        val styledStyles = resolveCharStyles(chars, matches, timeMs)
        val [prefixEmojis, suffixEmojis] = collectMatchEmojis(matches)
        if (prefixEmojis.isEmpty() && suffixEmojis.isEmpty()) {
            return FormattedCharSequence { sink ->
                for (i in chars.indices) {
                    if (!sink.accept(i, styledStyles[i], chars[i].codePoint)) {
                        return@FormattedCharSequence false
                    }
                }
                true
            }
        }
        return FormattedCharSequence { sink ->
            var outIndex = 0
            for (i in chars.indices) {
                val prefixEmoji = prefixEmojis[i]
                if (prefixEmoji != null) {
                    outIndex = emitEmojiToSink(sink, prefixEmoji, outIndex)
                    if (outIndex < 0) return@FormattedCharSequence false
                    if (!sink.accept(outIndex++, Style.EMPTY, ' '.code)) return@FormattedCharSequence false
                }
                if (!sink.accept(outIndex, styledStyles[i], chars[i].codePoint)) {
                    return@FormattedCharSequence false
                }
                outIndex += Character.charCount(chars[i].codePoint)
                val suffixEmoji = suffixEmojis[i]
                if (suffixEmoji != null) {
                    if (!sink.accept(outIndex++, Style.EMPTY, ' '.code)) return@FormattedCharSequence false
                    outIndex = emitEmojiToSink(sink, suffixEmoji, outIndex)
                    if (outIndex < 0) return@FormattedCharSequence false
                }
            }
            true
        }
    }

    /**
     * Extracts structured segments around [playerName] from a player's display name for the live UI preview.
     */
    fun extractPreviewParts(displayName: Component?, playerName: String): PreviewParts? {
        if (displayName == null || playerName.isBlank()) return null

        val chars = flatten(displayName.visualOrderText)
        if (chars.isEmpty()) return null

        val [plainText, offsets] = buildPlainTextAndOffsets(chars)
        val startUtf16 = findUsernameStart(plainText, playerName) ?: return null
        val endUtf16 = startUtf16 + playerName.length
        val nameRange = utf16RangeToIndexRange(offsets, startUtf16, endUtf16) ?: return null

        val rankUtf16 = findRankUtf16RangeBefore(plainText, startUtf16)
        val rankRange = rankUtf16?.let { utf16RangeToIndexRange(offsets, it.first, it.last + 1) }

        val emblemSearchEnd = trimTrailingNonLevelTags(plainText, rankUtf16?.first ?: startUtf16)
        val prefixEmblemUtf16 = findEmblemUtf16RangeBefore(plainText, emblemSearchEnd)
            ?.takeIf { isVanillaEmblem(chars, offsets, it) }
        val prefixEmblemRange = prefixEmblemUtf16?.let { utf16RangeToIndexRange(offsets, it.first, it.last + 1) }

        val levelSearchEnd = trimTrailingNonLevelTags(plainText, prefixEmblemUtf16?.first ?: emblemSearchEnd)
        val levelUtf16 = findLevelUtf16RangeBefore(plainText, levelSearchEnd)
        val levelRange = levelUtf16?.let { utf16RangeToIndexRange(offsets, it.first, it.last + 1) }

        val suffixEmblemUtf16 = findEmblemUtf16RangeAfter(plainText, endUtf16)
            ?.takeIf { isVanillaEmblem(chars, offsets, it) }
        val suffixEmblemRange = suffixEmblemUtf16?.let { utf16RangeToIndexRange(offsets, it.first, it.last + 1) }

        val beforeLevel = Component.empty()
        val levelOriginal = Component.empty()
        val betweenLevelAndPrefixEmblem = Component.empty()
        val prefixEmblemOriginal = Component.empty()
        val betweenPrefixEmblemAndRank = Component.empty()
        val rankOriginal = Component.empty()
        val betweenRankAndName = Component.empty()
        val nameOriginal = Component.empty()
        val betweenNameAndSuffixEmblem = Component.empty()
        val suffixEmblemOriginal = Component.empty()
        val suffix = Component.empty()

        var cursor = 0
        val levelText = if (levelRange != null) {
            appendRun(beforeLevel, chars, 0, levelRange.first)
            appendRun(levelOriginal, chars, levelRange.first, levelRange.last + 1)
            cursor = levelRange.last + 1
            extractRangeText(chars, levelRange)
        } else null

        val prefixEmblemText = if (prefixEmblemRange != null) {
            appendRun(betweenLevelAndPrefixEmblem, chars, cursor, prefixEmblemRange.first)
            appendRun(prefixEmblemOriginal, chars, prefixEmblemRange.first, prefixEmblemRange.last + 1)
            cursor = prefixEmblemRange.last + 1
            extractRangeText(chars, prefixEmblemRange)
        } else null

        val rankText = if (rankRange != null) {
            appendRun(betweenPrefixEmblemAndRank, chars, cursor, rankRange.first)
            appendRun(rankOriginal, chars, rankRange.first, rankRange.last + 1)
            cursor = rankRange.last + 1
            extractRangeText(chars, rankRange)
        } else null

        appendRun(betweenRankAndName, chars, cursor, nameRange.first)
        appendRun(nameOriginal, chars, nameRange.first, nameRange.last + 1)
        cursor = nameRange.last + 1

        val suffixEmblemText = if (suffixEmblemRange != null) {
            appendRun(betweenNameAndSuffixEmblem, chars, cursor, suffixEmblemRange.first)
            appendRun(suffixEmblemOriginal, chars, suffixEmblemRange.first, suffixEmblemRange.last + 1)
            cursor = suffixEmblemRange.last + 1
            extractRangeText(chars, suffixEmblemRange)
        } else null

        appendRun(suffix, chars, cursor, chars.size)

        return PreviewParts(
            beforeLevel = beforeLevel,
            levelTag = levelText,
            levelOriginal = levelOriginal,
            betweenLevelAndPrefixEmblem = betweenLevelAndPrefixEmblem,
            prefixEmblem = prefixEmblemText,
            prefixEmblemOriginal = prefixEmblemOriginal,
            betweenPrefixEmblemAndRank = betweenPrefixEmblemAndRank,
            rankTag = rankText,
            rankOriginal = rankOriginal,
            betweenRankAndName = betweenRankAndName,
            nameOriginal = nameOriginal,
            betweenNameAndSuffixEmblem = betweenNameAndSuffixEmblem,
            suffixEmblem = suffixEmblemText,
            suffixEmblemOriginal = suffixEmblemOriginal,
            suffix = suffix
        )
    }

    private fun extractRangeText(chars: List<StyledCodePoint>, range: IntRange): String = buildString {
        for (i in range) append(chars[i].text)
    }

    private fun flatten(sequence: FormattedCharSequence): List<StyledCodePoint> {
        val chars = ArrayList<StyledCodePoint>(32)
        sequence.accept { _, resolvedStyle, codePoint ->
            val text = if (Character.isBmpCodePoint(codePoint)) {
                codePoint.toChar().toString()
            } else {
                String(Character.toChars(codePoint))
            }
            chars.add(StyledCodePoint(codePoint, text, resolvedStyle))
            true
        }
        return chars
    }

    private fun buildPlainTextAndOffsets(chars: List<StyledCodePoint>): Pair<String, IntArray> {
        val offsets = IntArray(chars.size + 1)
        val plainText = buildString(chars.size) {
            for (i in chars.indices) {
                offsets[i] = length
                append(chars[i].text)
            }
            offsets[chars.size] = length
        }
        return plainText to offsets
    }

    private fun findSinglePlayerMatch(
        chars: List<StyledCodePoint>,
        plainText: String,
        offsets: IntArray,
        playerName: String,
        style: NameStyle
    ): StyledMatch? {
        val startUtf16 = findUsernameStart(plainText, playerName) ?: return null
        return buildMatchAt(chars, plainText, offsets, startUtf16, playerName.length, style)
    }

    private fun findAllPlayerMatches(
        chars: List<StyledCodePoint>,
        plainText: String,
        offsets: IntArray,
        stylesByNameLower: Map<String, Pair<String, NameStyle>>,
        isChatLine: Boolean
    ): List<StyledMatch> {
        val len = plainText.length
        if (len == 0 || stylesByNameLower.isEmpty()) return emptyList()

        var chatBodyStartUtf16: Int? = null
        var computedChatHeader = false
        var matches: MutableList<StyledMatch>? = null

        var i = 0
        while (i < len) {
            if (!isUsernameChar(plainText[i])) {
                i++
                continue
            }
            val start = i
            while (i < len && isUsernameChar(plainText[i])) {
                i++
            }
            val tokenLen = i - start
            if (tokenLen > MAX_USERNAME_LENGTH) continue

            val entry = stylesByNameLower[plainText.substring(start, i).lowercase()] ?: continue
            val style = entry.second

            if (isChatLine && !computedChatHeader) {
                chatBodyStartUtf16 = findChatBodyStartUtf16(plainText)
                computedChatHeader = true
            }

            val isMention = chatBodyStartUtf16 != null && start >= chatBodyStartUtf16
            if (isMention && !style.styleMentions) continue

            val built = buildMatchAt(chars, plainText, offsets, start, tokenLen, style, isMention) ?: continue
            if (matches == null) matches = ArrayList(2)
            matches.add(built)
        }
        return matches ?: emptyList()
    }

    private fun findChatBodyStartUtf16(plainText: String): Int? {
        val match = CHAT_HEADER_REGEX.find(plainText) ?: return null
        return match.range.last + 1
    }

    private fun buildMatchAt(
        chars: List<StyledCodePoint>,
        plainText: String,
        offsets: IntArray,
        nameStartUtf16: Int,
        nameLen: Int,
        style: NameStyle,
        isMention: Boolean = false
    ): StyledMatch? {
        val nameEndUtf16 = nameStartUtf16 + nameLen
        val nameRange = utf16RangeToIndexRange(offsets, nameStartUtf16, nameEndUtf16) ?: return null

        val rankUtf16 = findRankUtf16RangeBefore(plainText, nameStartUtf16)
        val emblemBeforeNameUtf16 = if (rankUtf16 != null) {
            findEmblemUtf16RangeBefore(plainText, nameStartUtf16)
                ?.takeIf { it.first > rankUtf16.last && isVanillaEmblem(chars, offsets, it) }
        } else null

        val preRankEnd = trimTrailingNonLevelTags(plainText, rankUtf16?.first ?: nameStartUtf16)
        val emblemBeforeRankUtf16 = findEmblemUtf16RangeBefore(plainText, preRankEnd)
            ?.takeIf { isVanillaEmblem(chars, offsets, it) }
        val levelEnd = trimTrailingNonLevelTags(plainText, emblemBeforeRankUtf16?.first ?: preRankEnd)
        val levelUtf16 = findLevelUtf16RangeBefore(plainText, levelEnd)
        val suffixEmblemUtf16 = findEmblemUtf16RangeAfter(plainText, nameEndUtf16)
            ?.takeIf { isVanillaEmblem(chars, offsets, it) }

        val segments = ArrayList<StyledSegment>(6)
        val customGroups = ArrayList<CustomPartGroup>(4)

        fun collectRanges(ranges: List<Pair<Int, Int>>, bold: Boolean, italic: Boolean, partStyle: CosmeticPartStyle?) {
            val built = ranges.mapNotNull { [s, e] ->
                utf16RangeToIndexRange(offsets, s, e)?.let { StyledSegment(it, bold, italic) }
            }
            if (built.isEmpty()) return
            if (partStyle != null) {
                customGroups.add(CustomPartGroup(built, partStyle))
            } else {
                segments.addAll(built)
            }
        }

        if (levelUtf16 != null && levelUtf16.last - levelUtf16.first >= 2) {
            val bracketStyle = style.partStyle(CosmeticPartFlags.KEY_LEVEL_BRACKETS)
            val levelStyle = style.partStyle(CosmeticPartFlags.KEY_LEVEL)
            if (style.styleLevelBrackets && bracketStyle != null) {
                collectRanges(
                    listOf(
                        levelUtf16.first to (levelUtf16.first + 1),
                        levelUtf16.last to (levelUtf16.last + 1)
                    ),
                    style.levelBracketsBold,
                    style.levelBracketsItalic,
                    bracketStyle
                )
            } else if (style.styleLevelBrackets) {
                collectRanges(
                    listOf(levelUtf16.first to (levelUtf16.first + 1)),
                    style.levelBracketsBold,
                    style.levelBracketsItalic,
                    null
                )
            }
            if (style.styleLevelTag) {
                collectRanges(
                    listOf((levelUtf16.first + 1) to levelUtf16.last),
                    style.levelBold,
                    style.levelItalic,
                    levelStyle
                )
            }
            if (style.styleLevelBrackets && bracketStyle == null) {
                collectRanges(
                    listOf(levelUtf16.last to (levelUtf16.last + 1)),
                    style.levelBracketsBold,
                    style.levelBracketsItalic,
                    null
                )
            }
        }

        val emblemStyle = style.partStyle(CosmeticPartFlags.KEY_EMBLEM)
        if (style.styleEmblem && emblemStyle != null) {
            val emblemRanges = buildList {
                if (emblemBeforeRankUtf16 != null) add(emblemBeforeRankUtf16.first to (emblemBeforeRankUtf16.last + 1))
                if (emblemBeforeNameUtf16 != null) add(emblemBeforeNameUtf16.first to (emblemBeforeNameUtf16.last + 1))
                if (suffixEmblemUtf16 != null) add(suffixEmblemUtf16.first to (suffixEmblemUtf16.last + 1))
            }
            collectRanges(emblemRanges, style.emblemBold, style.emblemItalic, emblemStyle)
        } else if (style.styleEmblem && emblemBeforeRankUtf16 != null) {
            collectRanges(
                listOf(emblemBeforeRankUtf16.first to (emblemBeforeRankUtf16.last + 1)),
                style.emblemBold,
                style.emblemItalic,
                null
            )
        }

        if (rankUtf16 != null) {
            val rankStyle = style.partStyle(CosmeticPartFlags.KEY_RANK)
            val rankPlusStyle = style.partStyle(CosmeticPartFlags.KEY_RANK_PLUS)
            // In a recognized rank tag, all pluses form one run before the closing bracket.
            val closingBracket = rankUtf16.last
            var plusStart = closingBracket
            while (plusStart > rankUtf16.first && plainText[plusStart - 1] == '+') {
                plusStart--
            }
            val rankEnd = closingBracket + 1

            if (plusStart < closingBracket) {
                val rankPrefix = rankUtf16.first to plusStart
                val rankSuffix = closingBracket to rankEnd
                if (style.styleRankTag) {
                    val rankRanges = if (rankStyle != null) listOf(rankPrefix, rankSuffix) else listOf(rankPrefix)
                    collectRanges(rankRanges, style.rankBold, style.rankItalic, rankStyle)
                }
                if (style.styleRankPlus) {
                    collectRanges(
                        listOf(plusStart to closingBracket),
                        style.rankPlusBold,
                        style.rankPlusItalic,
                        rankPlusStyle
                    )
                }
                if (style.styleRankTag && rankStyle == null) {
                    collectRanges(listOf(rankSuffix), style.rankBold, style.rankItalic, null)
                }
            } else if (style.styleRankTag) {
                collectRanges(
                    listOf(rankUtf16.first to rankEnd),
                    style.rankBold,
                    style.rankItalic,
                    rankStyle
                )
            }
        }

        if (style.styleEmblem && emblemStyle == null && emblemBeforeNameUtf16 != null) {
            collectRanges(
                listOf(emblemBeforeNameUtf16.first to (emblemBeforeNameUtf16.last + 1)),
                style.emblemBold,
                style.emblemItalic,
                null
            )
        }

        segments.add(StyledSegment(nameRange, style.bold, style.italic))

        if (style.styleEmblem && emblemStyle == null && suffixEmblemUtf16 != null) {
            collectRanges(
                listOf(suffixEmblemUtf16.first to (suffixEmblemUtf16.last + 1)),
                style.emblemBold,
                style.emblemItalic,
                null
            )
        }

        return StyledMatch(segments, customGroups, nameRange, style, isMention)
    }

    private fun trimTrailingNonLevelTags(plainText: String, beforeUtf16: Int): Int {
        if (beforeUtf16 <= 0) return beforeUtf16
        val prefix = plainText.substring(0, beforeUtf16)
        val match = TRAILING_NON_LEVEL_TAG_REGEX.find(prefix) ?: return beforeUtf16
        return match.range.first
    }

    private fun isLegacyChatColor(rgb: Int): Boolean = when (rgb) {
        0x000000, 0x0000AA, 0x00AA00, 0x00AAAA,
        0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA,
        0x555555, 0x5555FF, 0x55FF55, 0x55FFFF,
        0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF -> true
        else -> false
    }

    private fun isVanillaEmblem(chars: List<StyledCodePoint>, offsets: IntArray, utf16Range: IntRange): Boolean {
        val idxRange = utf16RangeToIndexRange(offsets, utf16Range.first, utf16Range.last + 1) ?: return false
        for (i in idxRange) {
            val style = chars[i].style
            if (style.font != FontDescription.DEFAULT) return false
            val color = style.color
            if (color != null && !isLegacyChatColor(color.value)) return false
        }
        return true
    }

    private fun nonLegacyRgb(rgb: Int): Int {
        val clean = rgb and 0xFFFFFF
        if (!isLegacyChatColor(clean)) return clean
        return if ((clean and 0xFF) == 0) clean or 0x01 else clean - 1
    }

    private fun findRankUtf16RangeBefore(plainText: String, beforeUtf16: Int): IntRange? {
        if (beforeUtf16 <= 0) return null
        val prefix = plainText.substring(0, beforeUtf16)
        val match = RANK_PREFIX_REGEX.find(prefix) ?: return null
        return match.groups[1]?.range
    }

    private fun findEmblemUtf16RangeBefore(plainText: String, beforeUtf16: Int): IntRange? {
        if (beforeUtf16 <= 0) return null
        val prefix = plainText.substring(0, beforeUtf16)
        val match = EMBLEM_BEFORE_REGEX.find(prefix) ?: return null
        return match.groups[1]?.range
    }

    private fun findEmblemUtf16RangeAfter(plainText: String, afterUtf16: Int): IntRange? {
        if (afterUtf16 >= plainText.length) return null
        val suffix = plainText.substring(afterUtf16)
        val match = EMBLEM_AFTER_REGEX.find(suffix) ?: return null
        val groupRange = match.groups[1]?.range ?: return null
        return (afterUtf16 + groupRange.first)..(afterUtf16 + groupRange.last)
    }

    private fun findLevelUtf16RangeBefore(plainText: String, beforeUtf16: Int): IntRange? {
        if (beforeUtf16 <= 0) return null
        val prefix = plainText.substring(0, beforeUtf16)
        val match = LEVEL_BEFORE_REGEX.find(prefix) ?: return null
        return match.groups[1]?.range
    }

    private fun utf16RangeToIndexRange(offsets: IntArray, startUtf16: Int, endUtf16: Int): IntRange? {
        val startIdx = offsets.binarySearch(startUtf16)
        val endIdx = offsets.binarySearch(endUtf16)
        if (startIdx !in 0..<endIdx) return null
        return startIdx until endIdx
    }

    internal fun findUsernameStart(plainText: String, playerName: String): Int? {
        if (playerName.isEmpty() || plainText.length < playerName.length) return null

        var exactMatch: Int? = null
        var fallbackMatch: Int? = null
        var searchFrom = 0

        while (searchFrom <= plainText.length - playerName.length) {
            val idx = plainText.indexOf(playerName, startIndex = searchFrom, ignoreCase = true)
            if (idx < 0) break

            val end = idx + playerName.length
            val leftBoundary = idx == 0 || !isUsernameChar(plainText[idx - 1])
            val rightBoundary = end == plainText.length || !isUsernameChar(plainText[end])
            if (leftBoundary && rightBoundary) {
                fallbackMatch = idx
                if (plainText.regionMatches(idx, playerName, 0, playerName.length, ignoreCase = false)) {
                    exactMatch = idx
                }
            }
            searchFrom = idx + 1
        }

        return exactMatch ?: fallbackMatch
    }

    private fun isUsernameChar(ch: Char): Boolean =
        ch in 'a'..'z' || ch in 'A'..'Z' || ch in '0'..'9' || ch == '_'

    private fun resolveCharStyles(
        chars: List<StyledCodePoint>,
        matches: List<StyledMatch>,
        timeMs: Long
    ): Array<Style> {
        val styles = Array(chars.size) { chars[it].style }

        val minLuminance = if (OtherSettings.cosmeticsBrightenDarkNames) {
            OtherSettings.cosmeticsMinLuminance / 100f
        } else {
            0f
        }

        for (match in matches) {
            var totalLen = 0
            for (seg in match.segments) {
                totalLen += (seg.range.last - seg.range.first + 1)
            }
            if (totalLen > 0) {
                var pos = 0
                for (seg in match.segments) {
                    for (i in seg.range) {
                        val rgb = nonLegacyRgb(match.style.colorAt(pos++, totalLen, timeMs, minLuminance))
                        styles[i] = styles[i]
                            .withColor(McTextColor.fromRgb(rgb))
                            .withBold(seg.bold)
                            .withItalic(seg.italic)
                    }
                }
            }

            for (group in match.customGroups) {
                var groupLen = 0
                for (seg in group.segments) {
                    groupLen += (seg.range.last - seg.range.first + 1)
                }
                if (groupLen <= 0) continue
                var gPos = 0
                for (seg in group.segments) {
                    for (i in seg.range) {
                        val rgb = nonLegacyRgb(group.partStyle.colorAt(gPos++, groupLen, timeMs, minLuminance))
                        styles[i] = styles[i]
                            .withColor(McTextColor.fromRgb(rgb))
                            .withBold(seg.bold)
                            .withItalic(seg.italic)
                    }
                }
            }
        }

        return styles
    }

    private fun collectMatchEmojis(matches: List<StyledMatch>): Pair<Map<Int, EmojiData>, Map<Int, EmojiData>> {
        if (!OtherSettings.cosmeticsNameEmojis) return emptyMap<Int, EmojiData>() to emptyMap()
        var prefixes: MutableMap<Int, EmojiData>? = null
        var suffixes: MutableMap<Int, EmojiData>? = null
        for (match in matches) {
            if (match.isMention) continue
            val prefix = CosmeticEmojis.findById(match.style.prefixEmojiId)
            if (prefix != null) {
                if (prefixes == null) prefixes = HashMap(2)
                prefixes[match.nameRange.first] = prefix
            }
            val suffix = CosmeticEmojis.findById(match.style.suffixEmojiId)
            if (suffix != null) {
                if (suffixes == null) suffixes = HashMap(2)
                suffixes[match.nameRange.last] = suffix
            }
        }
        return (prefixes ?: emptyMap()) to (suffixes ?: emptyMap())
    }

    private fun emitEmojiToSink(sink: FormattedCharSink, emoji: EmojiData, startIndex: Int): Int {
        var idx = startIndex
        if (emoji.font != null) {
            if (!sink.accept(idx, emoji.spriteStyle(Style.EMPTY), 0xFFFC)) return -1
            return idx + 1
        }
        var ok = true
        StringDecomposer.iterateFormatted(emoji.text, Style.EMPTY) { _, repStyle, cp ->
            if (!sink.accept(idx, repStyle, cp)) {
                ok = false
                return@iterateFormatted false
            }
            idx += Character.charCount(cp)
            true
        }
        return if (ok) idx else -1
    }

    private fun rebuildComponent(
        chars: List<StyledCodePoint>,
        matches: List<StyledMatch>,
        timeMs: Long
    ): Component {
        val styles = resolveCharStyles(chars, matches, timeMs)
        val [prefixEmojis, suffixEmojis] = collectMatchEmojis(matches)
        val result = Component.empty()
        var runStyle = styles[0]
        val buffer = StringBuilder()

        fun flushBuffer() {
            if (buffer.isNotEmpty()) {
                result.append(Component.literal(buffer.toString()).withStyle(runStyle))
                buffer.setLength(0)
            }
        }

        for (i in chars.indices) {
            val prefixEmoji = prefixEmojis[i]
            if (prefixEmoji != null) {
                flushBuffer()
                result.append(prefixEmoji.component())
                result.append(Component.literal(" ").withStyle(Style.EMPTY))
            }

            val style = styles[i]
            if (style != runStyle) {
                flushBuffer()
                runStyle = style
            }
            buffer.append(chars[i].text)

            val suffixEmoji = suffixEmojis[i]
            if (suffixEmoji != null) {
                flushBuffer()
                result.append(Component.literal(" ").withStyle(Style.EMPTY))
                result.append(suffixEmoji.component())
            }
        }
        flushBuffer()
        return result
    }

    private fun appendRun(target: MutableComponent, chars: List<StyledCodePoint>, start: Int, end: Int) {
        if (start >= end) return
        var runStyle = chars[start].style
        val buffer = StringBuilder()

        for (i in start until end) {
            (val text, val style) = chars[i]
            if (style != runStyle) {
                target.append(Component.literal(buffer.toString()).withStyle(runStyle))
                buffer.setLength(0)
                runStyle = style
            }
            buffer.append(text)
        }
        if (buffer.isNotEmpty()) {
            target.append(Component.literal(buffer.toString()).withStyle(runStyle))
        }
    }
}