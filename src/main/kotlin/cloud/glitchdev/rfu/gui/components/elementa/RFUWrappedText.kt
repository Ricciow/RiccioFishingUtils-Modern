/*
 * Copyright (C) 2026 EssentialGG (Elementa)
 * Copyright (C) 2026 Riccio (Modifications)
 * Adapted from Elementa's UIWrappedText.
 */

package cloud.glitchdev.rfu.gui.components.elementa

import cloud.glitchdev.rfu.config.categories.OtherSettings
import cloud.glitchdev.rfu.data.other.EmojiPreferences
import cloud.glitchdev.rfu.feature.other.EmojiFeature
import gg.essential.elementa.VanillaFontRenderer
import gg.essential.elementa.components.UIWrappedText
import gg.essential.elementa.constraints.CenterConstraint
import gg.essential.elementa.dsl.basicHeightConstraint
import gg.essential.elementa.dsl.width
import gg.essential.elementa.font.FontProvider
import gg.essential.elementa.font.extractMcScale
import gg.essential.elementa.renderer.ElementaExtractor
import gg.essential.elementa.utils.getStringSplitToWidth
import net.minecraft.ChatFormatting
import net.minecraft.client.Minecraft
import net.minecraft.client.StringSplitter
import net.minecraft.network.chat.FormattedText
import net.minecraft.network.chat.Style
import net.minecraft.network.chat.TextColor
import java.awt.Color
import kotlin.math.floor

/** Wrapped text for RFU screens that can contain inline emoji sprites. */
class RFUWrappedText(
    text: String = "",
    shadow: Boolean = true,
    shadowColor: Color? = null,
    private val centered: Boolean = false,
    private val maxLines: Int = Int.MAX_VALUE,
) : UIWrappedText(text, shadow, shadowColor, centered) {
    private var cachedText: String? = null
    private var cachedWidth: Float = Float.NaN
    private var cachedScale: Float = Float.NaN
    private var cachedFont: FontProvider? = null
    private var cachedEmojisEnabled: Boolean = false
    private var cachedEmojiVersion: Long = -1L
    private var cachedFullLines: List<String> = emptyList()
    private var cachedWrappedLines: List<String> = emptyList()

    init {
        require(maxLines > 0)
        setHeight(basicHeightConstraint { getHeightForLines(getWrappedLines().size) })
    }

    private fun refreshWrappedCache() {
        val text = getText()
        val width = getWidth()
        val scale = getTextScale()
        val font = getFontProvider()
        val emojisEnabled = OtherSettings.emojis
        val emojiVersion = EmojiPreferences.disabledVersion
        if (
            text == cachedText &&
            width == cachedWidth &&
            scale == cachedScale &&
            font === cachedFont &&
            emojisEnabled == cachedEmojisEnabled &&
            emojiVersion == cachedEmojiVersion
        ) return

        val fullLines = wrapText(text, width, scale, font, ensureSpaceAtEndOfLines = false).map { it.trimEnd() }
        val wrappedLines = if (fullLines.size <= maxLines) {
            fullLines
        } else {
            val clampedWidth = width.coerceAtLeast(0f)
            val suffix = (3 downTo 0).map { ".".repeat(it) }.first { it.width(scale, font) <= clampedWidth }
            val remainingWidth = clampedWidth - suffix.width(scale, font)
            val lastLine = if (remainingWidth > 0f) {
                wrapText(fullLines[maxLines - 1], remainingWidth, scale, font, ensureSpaceAtEndOfLines = false)
                    .firstOrNull().orEmpty().trimEnd()
                    .takeIf { it.width(scale, font) <= remainingWidth }.orEmpty()
            } else ""
            fullLines.take(maxLines - 1) + (lastLine + ChatFormatting.RESET + suffix)
        }

        cachedText = text
        cachedWidth = width
        cachedScale = scale
        cachedFont = font
        cachedEmojisEnabled = emojisEnabled
        cachedEmojiVersion = emojiVersion
        cachedFullLines = fullLines
        cachedWrappedLines = wrappedLines
    }

    fun getHeightForLines(lineCount: Int): Float {
        if (lineCount <= 0) return 0f
        val font = getFontProvider()
        val lastLineHeight = font.getBaseLineHeight() + font.getBelowLineHeight() +
            (if (getShadow()) font.getShadowHeight() else 0f)
        val topPadding = if (constraints.y is CenterConstraint) font.getBelowLineHeight() else 0f
        return ((lineCount - 1) * 9f + lastLineHeight + topPadding) * getTextScale()
    }

    fun getFullWrappedLines(): List<String> {
        refreshWrappedCache()
        return cachedFullLines
    }

    fun getWrappedLines(): List<String> {
        refreshWrappedCache()
        return cachedWrappedLines
    }

    override fun extractComponent(extractor: ElementaExtractor) {
        val scale = getTextScale()
        val font = getFontProvider()
        val y = getTop() + if (constraints.y is CenterConstraint) font.getBelowLineHeight() * scale else 0f
        getWrappedLines().forEachIndexed { index, line ->
            val xOffset = if (centered) (getWidth() - line.width(scale, font)) / 2f else 0f
            font.extractMcScale(
                extractor, line, getColor(), getLeft() + xOffset, y + index * 9f * scale,
                scale, getShadow(), if (getShadow()) getShadowColor() else null
            )
        }
    }

    companion object {
        private val AMPERSAND_COLOR_REGEX = Regex("&([0-9a-fk-or])")
        private val LEGACY_COLORS: Map<TextColor, ChatFormatting> = ChatFormatting.entries.mapNotNull { format ->
            TextColor.fromLegacyFormat(format)?.let { it to format }
        }.toMap()

        fun wrapText(
            text: String,
            maxLineWidth: Float,
            scale: Float,
            fontProvider: FontProvider,
            ensureSpaceAtEndOfLines: Boolean = true,
            processColorCodes: Boolean = true,
        ): List<String> {
            if (fontProvider !is VanillaFontRenderer || scale <= 0f || (!processColorCodes && !EmojiFeature.hasEmojis(text))) {
                return getStringSplitToWidth(text, maxLineWidth, scale, ensureSpaceAtEndOfLines, processColorCodes, fontProvider)
            }
            val font = Minecraft.getInstance().font
            val width = floor(maxLineWidth / scale - if (ensureSpaceAtEndOfLines) font.width(" ") else 0).toInt().coerceAtLeast(1)
            if (processColorCodes) return text.split('\n').flatMap { line ->
                splitStringToWidth(line, width, font.splitter).ifEmpty { listOf("") }
            }

            val lines = mutableListOf<String>()
            var start = 0
            while (start < text.length) {
                val remaining = text.substring(start)
                val head = font.plainSubstrByWidth(remaining, width)
                val length = when {
                    head.length == remaining.length -> head.length
                    head.isEmpty() -> EmojiFeature.findEmojiMatches(remaining).firstOrNull { it.start == 0 }?.end
                        ?: Character.charCount(remaining.codePointAt(0))
                    head.contains(' ') -> head.lastIndexOf(' ') + 1
                    else -> head.length
                }
                lines.add(remaining.substring(0, length))
                start += length
            }
            return lines.ifEmpty { listOf("") }
        }

        private fun splitStringToWidth(text: String, width: Int, splitter: StringSplitter): List<String> {
            var source = if (text.contains('&')) text.replace(AMPERSAND_COLOR_REGEX, "§$1") else text
            val initialMatches = EmojiFeature.findEmojiMatches(source)
            val textMatches = initialMatches.filter { it.emoji.font == null }
            val finalMatches = if (textMatches.isNotEmpty()) {
                source = buildString {
                    var end = 0
                    for (match in textMatches) {
                        append(source, end, match.start)
                        append(match.emoji.text)
                        end = match.end
                    }
                    append(source, end, source.length)
                }
                EmojiFeature.findEmojiMatches(source)
            } else {
                initialMatches
            }
            val sourceChars = EmojiFeature.readChars(source, Style.EMPTY, formatted = true)
            val chars = if (finalMatches.isEmpty()) sourceChars else EmojiFeature.replaceChars(sourceChars, finalMatches)
            val formatted = toCompositeFormattedText(chars)
            val lines = EmojiFeature.measureRawText { splitter.splitLines(formatted, width, Style.EMPTY) }
            var charIndex = 0
            return lines.map { line ->
                //~ if >=26.4 'line.string' -> 'line.getString(Int.MAX_VALUE)' {
                val lineText = line.getString(Int.MAX_VALUE)
                //~}
                val count = lineText.codePointCount(0, lineText.length)
                val start = charIndex
                charIndex += count
                val rawStart = if (start == 0) 0 else chars.getOrNull(start)?.start ?: source.length
                val raw = if (count == 0) "" else source.substring(rawStart, chars[charIndex - 1].end)
                val sourceStyle = sourceChars.firstOrNull { it.start >= rawStart }?.style ?: Style.EMPTY
                val prefix = if (count > 0) legacyStyle(sourceStyle) else ""
                if (charIndex < chars.size && (chars[charIndex].codepoint == 32 || chars[charIndex].codepoint == 10)) charIndex++
                prefix + raw
            }
        }

        private fun toCompositeFormattedText(chars: List<EmojiFeature.StyledChar>): FormattedText {
            if (chars.isEmpty()) return FormattedText.EMPTY
            val parts = mutableListOf<FormattedText>()
            val run = StringBuilder()
            var runStyle = chars[0].style
            for (char in chars) {
                if (char.style != runStyle) {
                    parts.add(FormattedText.of(run.toString(), runStyle))
                    run.setLength(0)
                    runStyle = char.style
                }
                run.appendCodePoint(char.codepoint)
            }
            if (run.isNotEmpty()) {
                parts.add(FormattedText.of(run.toString(), runStyle))
            }
            return if (parts.size == 1) parts[0] else FormattedText.composite(parts)
        }

        private fun legacyStyle(style: Style): String = buildString {
            append(ChatFormatting.RESET)
            style.color?.let { LEGACY_COLORS[it]?.let(::append) }
            if (style.isBold) append(ChatFormatting.BOLD)
            if (style.isItalic) append(ChatFormatting.ITALIC)
            if (style.isUnderlined) append(ChatFormatting.UNDERLINE)
            if (style.isStrikethrough) append(ChatFormatting.STRIKETHROUGH)
            if (style.isObfuscated) append(ChatFormatting.OBFUSCATED)
        }
    }
}
