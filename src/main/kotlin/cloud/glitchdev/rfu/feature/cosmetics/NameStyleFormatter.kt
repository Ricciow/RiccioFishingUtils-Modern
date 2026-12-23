package cloud.glitchdev.rfu.feature.cosmetics

import cloud.glitchdev.rfu.config.categories.OtherSettings
import cloud.glitchdev.rfu.constants.text.EmojiData
import cloud.glitchdev.rfu.feature.cosmetics.CosmeticTextParser.StyledCodePoint
import cloud.glitchdev.rfu.feature.cosmetics.CosmeticTextParser.StyledMatch
import cloud.glitchdev.rfu.model.cosmetics.CosmeticEmojis
import cloud.glitchdev.rfu.model.cosmetics.NameStyle
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.MutableComponent
import net.minecraft.network.chat.Style
import net.minecraft.network.chat.TextColor as McTextColor
import net.minecraft.util.FormattedCharSequence
import net.minecraft.util.FormattedCharSink
import net.minecraft.util.StringDecomposer

/**
 * Applies resolved [NameStyle] colors, formatting flags, and prefix/suffix emojis
 * to parsed Minecraft [Component]s and [FormattedCharSequence]s.
 */
object NameStyleFormatter {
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

    fun prepareNameTag(
        original: Component,
        playerName: String,
        style: NameStyle
    ): PreparedComponent? {
        if (playerName.isBlank()) return null
        val chars = CosmeticTextParser.flatten(original.visualOrderText)
        if (chars.isEmpty()) return null

        val [plainText, offsets] = CosmeticTextParser.buildPlainTextAndOffsets(chars)
        val match = CosmeticTextParser.findSinglePlayerMatch(chars, plainText, offsets, playerName, style) ?: return null
        return PreparedComponent(chars, listOf(match), style.isAnimated)
    }

    fun prepareComponent(
        original: Component,
        stylesByNameLower: Map<String, Pair<String, NameStyle>>
    ): PreparedComponent? {
        if (stylesByNameLower.isEmpty()) return null
        val chars = CosmeticTextParser.flatten(original.visualOrderText)
        if (chars.isEmpty()) return null

        val [plainText, offsets] = CosmeticTextParser.buildPlainTextAndOffsets(chars)
        val matches = CosmeticTextParser.findAllPlayerMatches(chars, plainText, offsets, stylesByNameLower, isChatLine = false)
        if (matches.isEmpty()) return null

        return PreparedComponent(chars, matches, matches.any { it.style.isAnimated })
    }

    fun prepareCharSequence(
        original: FormattedCharSequence,
        stylesByNameLower: Map<String, Pair<String, NameStyle>>,
        forceMention: Boolean = false
    ): PreparedCharSequence? {
        if (stylesByNameLower.isEmpty()) return null
        val chars = CosmeticTextParser.flatten(original)
        if (chars.isEmpty()) return null

        val [plainText, offsets] = CosmeticTextParser.buildPlainTextAndOffsets(chars)
        val matches = CosmeticTextParser.findAllPlayerMatches(
            chars,
            plainText,
            offsets,
            stylesByNameLower,
            isChatLine = true,
            forceMention = forceMention
        )
        if (matches.isEmpty()) return null

        return PreparedCharSequence(chars, matches, matches.any { it.style.isAnimated })
    }

    /**
     * Extracts structured segments around [playerName] from a player's display name for the live UI preview.
     */
    fun extractPreviewParts(displayName: Component?, playerName: String): PreviewParts? {
        if (displayName == null || playerName.isBlank()) return null
        val chars = CosmeticTextParser.flatten(displayName.visualOrderText)
        if (chars.isEmpty()) return null

        val [plainText, offsets] = CosmeticTextParser.buildPlainTextAndOffsets(chars)
        val ranges = CosmeticTextParser.findPreviewIndexRanges(chars, plainText, offsets, playerName) ?: return null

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
        fun consumePart(range: IntRange?, beforeTarget: MutableComponent, partTarget: MutableComponent): String? {
            if (range == null) return null
            appendRun(beforeTarget, chars, cursor, range.first)
            appendRun(partTarget, chars, range.first, range.last + 1)
            cursor = range.last + 1
            return extractRangeText(chars, range)
        }

        val levelText = consumePart(ranges.level, beforeLevel, levelOriginal)
        val prefixEmblemText = consumePart(ranges.prefixEmblem, betweenLevelAndPrefixEmblem, prefixEmblemOriginal)
        val rankText = consumePart(ranges.rank, betweenPrefixEmblemAndRank, rankOriginal)
        consumePart(ranges.name, betweenRankAndName, nameOriginal)
        val suffixEmblemText = consumePart(ranges.suffixEmblem, betweenNameAndSuffixEmblem, suffixEmblemOriginal)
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

    internal fun collectMatchEmojis(matches: List<StyledMatch>): Pair<Map<Int, EmojiData>, Map<Int, EmojiData>> {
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
            applyColorRun(styles, match.segments) { pos, len ->
                match.style.colorAt(pos, len, timeMs, minLuminance)
            }
            for (group in match.customGroups) {
                applyColorRun(styles, group.segments) { pos, len ->
                    group.partStyle.colorAt(pos, len, timeMs, minLuminance)
                }
            }
        }
        return styles
    }

    private inline fun applyColorRun(
        styles: Array<Style>,
        segments: List<CosmeticTextParser.StyledSegment>,
        colorAt: (Int, Int) -> Int
    ) {
        var totalLen = 0
        for (seg in segments) totalLen += (seg.range.last - seg.range.first + 1)
        if (totalLen <= 0) return
        var pos = 0
        for (seg in segments) {
            for (i in seg.range) {
                val rgb = CosmeticTextParser.nonLegacyRgb(colorAt(pos++, totalLen))
                styles[i] = styles[i]
                    .withColor(McTextColor.fromRgb(rgb))
                    .withBold(seg.bold)
                    .withItalic(seg.italic)
            }
        }
    }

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
                    if (!sink.accept(i, styledStyles[i], chars[i].codePoint)) return@FormattedCharSequence false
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
                if (!sink.accept(outIndex, styledStyles[i], chars[i].codePoint)) return@FormattedCharSequence false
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

    private fun extractRangeText(chars: List<StyledCodePoint>, range: IntRange): String = buildString {
        for (i in range) append(chars[i].text)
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
