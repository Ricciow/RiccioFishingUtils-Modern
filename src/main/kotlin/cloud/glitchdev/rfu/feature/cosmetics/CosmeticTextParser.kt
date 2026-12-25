package cloud.glitchdev.rfu.feature.cosmetics

import cloud.glitchdev.rfu.model.cosmetics.CosmeticPartFlags
import cloud.glitchdev.rfu.model.cosmetics.CosmeticPartStyle
import cloud.glitchdev.rfu.model.cosmetics.NameStyle
import net.minecraft.network.chat.FontDescription
import net.minecraft.network.chat.FormattedText
import net.minecraft.network.chat.Style
import net.minecraft.util.FormattedCharSequence
import net.minecraft.util.StringDecomposer
import java.util.Optional

internal object CosmeticTextParser {
    private const val MAX_USERNAME_LENGTH = 16

    // Non-emblem Hypixel SkyBlock icons
    private const val NON_EMBLEM_ICONS = "\u2692\u127E\u2672\u2600\u24B7"

    // List status indicators
    private const val STATUS_AND_SEPARATOR_CHARS = "\u25CF"

    private const val EMBLEM_EXCLUDED_CHARS = "$NON_EMBLEM_ICONS$STATUS_AND_SEPARATOR_CHARS\uE000-\uF8FF\uFFFC"

    // Optional non-level bracketed badges/tags and decorative symbols
    private const val INTERVENING_TAGS_PATTERN =
        """(?:\s+(?:\[(?!\d{1,4}\])[^\]]{1,24}\]|[^\sA-Za-z0-9_\[\]:$STATUS_AND_SEPARATOR_CHARS]+))*"""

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

    data class StyledCodePoint(val codePoint: Int, val text: String, val style: Style)

    data class StyledSegment(
        val range: IntRange,
        val bold: Boolean,
        val italic: Boolean
    )

    data class CustomPartGroup(
        val segments: List<StyledSegment>,
        val partStyle: CosmeticPartStyle
    )

    data class StyledMatch(
        val segments: List<StyledSegment>,
        val customGroups: List<CustomPartGroup>,
        val nameRange: IntRange,
        val style: NameStyle,
        val isMention: Boolean = false
    )

    data class PreviewIndexRanges(
        val level: IntRange?,
        val prefixEmblem: IntRange?,
        val rank: IntRange?,
        val name: IntRange,
        val suffixEmblem: IntRange?
    )

    private class TokenMatcher(
        private val stylesByNameLower: Map<String, Pair<String, NameStyle>>
    ) {
        private val token = StringBuilder(MAX_USERNAME_LENGTH)
        private var tokenLen = 0

        fun feedCodePoint(codePoint: Int): Boolean {
            if (codePoint < 128 && isUsernameChar(codePoint.toChar())) {
                tokenLen++
                if (tokenLen <= MAX_USERNAME_LENGTH) {
                    val ch = codePoint.toChar()
                    token.append(if (ch in 'A'..'Z') (ch.code + 32).toChar() else ch)
                }
                return false
            }
            return flush()
        }

        fun feedFormattedString(chunk: String): Boolean {
            val len = chunk.length
            var i = 0
            while (i < len) {
                val ch = chunk[i]
                if (ch == '\u00A7' && i + 1 < len) {
                    i += 2
                    continue
                }
                if (feedCodePoint(ch.code)) return true
                i++
            }
            return false
        }

        fun flush(): Boolean {
            if (tokenLen == 0) return false
            val hit = tokenLen <= MAX_USERNAME_LENGTH && stylesByNameLower.containsKey(token.toString())
            token.setLength(0)
            tokenLen = 0
            return hit
        }
    }

    fun hasPotentialPlayerMatch(
        sequence: FormattedCharSequence,
        stylesByNameLower: Map<String, Pair<String, NameStyle>>
    ): Boolean {
        if (stylesByNameLower.isEmpty()) return false
        val matcher = TokenMatcher(stylesByNameLower)
        var matched = false
        sequence.accept { _, _, codePoint ->
            if (matcher.feedCodePoint(codePoint)) {
                matched = true
                return@accept false
            }
            true
        }
        return matched || matcher.flush()
    }

    //~ if >=26.4 'visit(' -> 'visitUnbounded(' {
    fun hasPotentialPlayerMatch(
        text: FormattedText,
        stylesByNameLower: Map<String, Pair<String, NameStyle>>
    ): Boolean {
        if (stylesByNameLower.isEmpty()) return false
        val matcher = TokenMatcher(stylesByNameLower)
        val consumer = FormattedText.StyledContentConsumer<Unit> { _, chunk ->
            if (matcher.feedFormattedString(chunk)) Optional.of(Unit) else Optional.empty()
        }
        if (text.visitUnbounded(consumer, Style.EMPTY).isPresent) return true
        return matcher.flush()
    }
    //~}

    fun hasChatHeader(sequence: FormattedCharSequence): Boolean {
        val plain = buildString(64) {
            sequence.accept { _, _, codePoint ->
                appendCodePoint(codePoint)
                true
            }
        }
        return findChatBodyStartUtf16(plain) != null
    }

    fun findChatBodyStartUtf16(plainText: String): Int? {
        val match = CHAT_HEADER_REGEX.find(plainText) ?: return null
        return match.range.last + 1
    }

    fun flatten(sequence: FormattedCharSequence): List<StyledCodePoint> {
        val chars = ArrayList<StyledCodePoint>(32)
        sequence.accept { _, resolvedStyle, codePoint ->
            chars.add(toStyledCodePoint(codePoint, resolvedStyle))
            true
        }
        return chars
    }

    fun flattenLogical(formattedText: FormattedText): List<StyledCodePoint> {
        val chars = ArrayList<StyledCodePoint>(64)
        StringDecomposer.iterateFormatted(formattedText, Style.EMPTY) { _, resolvedStyle, codePoint ->
            chars.add(toStyledCodePoint(codePoint, resolvedStyle))
            true
        }
        return chars
    }

    private fun toStyledCodePoint(codePoint: Int, style: Style): StyledCodePoint {
        val text = if (Character.isBmpCodePoint(codePoint)) {
            codePoint.toChar().toString()
        } else {
            String(Character.toChars(codePoint))
        }
        return StyledCodePoint(codePoint, text, style)
    }

    fun buildPlainTextAndOffsets(chars: List<StyledCodePoint>): Pair<String, IntArray> {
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

    fun findSinglePlayerMatch(
        chars: List<StyledCodePoint>,
        plainText: String,
        offsets: IntArray,
        playerName: String,
        style: NameStyle
    ): StyledMatch? {
        val startUtf16 = findUsernameStart(plainText, playerName) ?: return null
        return buildMatchAt(chars, plainText, offsets, startUtf16, playerName.length, style)
    }

    fun findAllPlayerMatches(
        chars: List<StyledCodePoint>,
        plainText: String,
        offsets: IntArray,
        stylesByNameLower: Map<String, Pair<String, NameStyle>>,
        isChatLine: Boolean,
        forceMention: Boolean = false,
        precomputedChatBodyStartUtf16: Int? = null,
        hasPrecomputedChatHeader: Boolean = false
    ): List<StyledMatch> {
        val len = plainText.length
        if (len == 0 || stylesByNameLower.isEmpty()) return emptyList()

        var chatBodyStartUtf16: Int? = precomputedChatBodyStartUtf16
        var computedChatHeader = forceMention || hasPrecomputedChatHeader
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

            val isMention = forceMention || (chatBodyStartUtf16 != null && start >= chatBodyStartUtf16)
            if (isMention && !style.styleMentions) continue

            val built = buildMatchAt(chars, plainText, offsets, start, tokenLen, style, isMention) ?: continue
            if (matches == null) matches = ArrayList(2)
            matches.add(built)
        }
        return matches ?: emptyList()
    }

    fun findPreviewIndexRanges(
        chars: List<StyledCodePoint>,
        plainText: String,
        offsets: IntArray,
        playerName: String
    ): PreviewIndexRanges? {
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

        return PreviewIndexRanges(
            level = levelRange,
            prefixEmblem = prefixEmblemRange,
            rank = rankRange,
            name = nameRange,
            suffixEmblem = suffixEmblemRange
        )
    }

    fun isLegacyChatColor(rgb: Int): Boolean = when (rgb) {
        0x000000, 0x0000AA, 0x00AA00, 0x00AAAA,
        0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA,
        0x555555, 0x5555FF, 0x55FF55, 0x55FFFF,
        0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF -> true
        else -> false
    }

    fun nonLegacyRgb(rgb: Int): Int {
        val clean = rgb and 0xFFFFFF
        if (!isLegacyChatColor(clean)) return clean
        return if ((clean and 0xFF) == 0) clean or 0x01 else clean - 1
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

    private fun findRankUtf16RangeBefore(plainText: String, beforeUtf16: Int): IntRange? {
        if (beforeUtf16 <= 0) return null
        return RANK_PREFIX_REGEX.find(plainText.substring(0, beforeUtf16))?.groups?.get(1)?.range
    }

    private fun findEmblemUtf16RangeBefore(plainText: String, beforeUtf16: Int): IntRange? {
        if (beforeUtf16 <= 0) return null
        return EMBLEM_BEFORE_REGEX.find(plainText.substring(0, beforeUtf16))?.groups?.get(1)?.range
    }

    private fun findEmblemUtf16RangeAfter(plainText: String, afterUtf16: Int): IntRange? {
        if (afterUtf16 >= plainText.length) return null
        val groupRange = EMBLEM_AFTER_REGEX.find(plainText.substring(afterUtf16))?.groups?.get(1)?.range ?: return null
        return (afterUtf16 + groupRange.first)..(afterUtf16 + groupRange.last)
    }

    private fun findLevelUtf16RangeBefore(plainText: String, beforeUtf16: Int): IntRange? {
        if (beforeUtf16 <= 0) return null
        return LEVEL_BEFORE_REGEX.find(plainText.substring(0, beforeUtf16))?.groups?.get(1)?.range
    }

    private fun utf16RangeToIndexRange(offsets: IntArray, startUtf16: Int, endUtf16: Int): IntRange? {
        val startIdx = offsets.binarySearch(startUtf16)
        val endIdx = offsets.binarySearch(endUtf16)
        if (startIdx !in 0..<endIdx) return null
        return startIdx until endIdx
    }

    fun findUsernameStart(plainText: String, playerName: String): Int? {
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
}
