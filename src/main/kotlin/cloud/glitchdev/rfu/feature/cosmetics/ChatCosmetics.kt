package cloud.glitchdev.rfu.feature.cosmetics

import cloud.glitchdev.rfu.config.categories.OtherSettings
import cloud.glitchdev.rfu.constants.text.EmojiData
import cloud.glitchdev.rfu.feature.cosmetics.CosmeticTextParser.StyledCodePoint
import cloud.glitchdev.rfu.feature.other.EmojiFeature
import cloud.glitchdev.rfu.mixin.StringSplitterAccessor
import cloud.glitchdev.rfu.utils.World
import com.google.common.collect.MapMaker
import net.minecraft.ChatFormatting
import net.minecraft.client.ComponentCollector
import net.minecraft.client.Minecraft
import net.minecraft.client.StringSplitter
import net.minecraft.client.gui.Font
import net.minecraft.client.multiplayer.chat.GuiMessage
import net.minecraft.locale.Language
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.FormattedText
import net.minecraft.network.chat.Style
import net.minecraft.util.FormattedCharSequence
import net.minecraft.util.StringDecomposer
import java.util.Optional

object ChatCosmetics {
    private val WRAP_INDENT: FormattedCharSequence = FormattedCharSequence.codepoint(' '.code, Style.EMPTY)

    private val scannedLines: MutableMap<FormattedCharSequence, Any> = MapMaker().weakKeys().makeMap()
    private val matchedLines: MutableMap<FormattedCharSequence, Any> = MapMaker().weakKeys().makeMap()
    private val bodyContinuationLines: MutableMap<FormattedCharSequence, Boolean> = MapMaker().weakKeys().makeMap()
    private val renderCache: MutableMap<FormattedCharSequence, AnimatedRenderEntry<FormattedCharSequence>> =
        MapMaker().weakKeys().makeMap()

    internal fun clearCaches() {
        scannedLines.clear()
        matchedLines.clear()
        renderCache.clear()
    }

    @JvmStatic
    fun layoutKey(): Long {
        var bits = CosmeticsManager.currentChatLayoutVersion shl 3
        if (World.isInSkyblock) bits = bits or 1L
        if (OtherSettings.cosmeticsEnabled) bits = bits or 2L
        if (OtherSettings.cosmeticsNameEmojis) bits = bits or 4L
        return bits
    }

    @JvmStatic
    fun hasPotentialMatch(message: GuiMessage): Boolean {
        val styles = CosmeticsManager.activeChatStylesOrNull() ?: return false
        return CosmeticTextParser.hasPotentialPlayerMatch(message.content(), styles)
    }

    @JvmStatic
    fun shouldRefresh(messages: List<GuiMessage>, hadCosmeticWrappedLines: Boolean): Boolean {
        if (messages.isEmpty()) return false
        if (hadCosmeticWrappedLines) return true
        val styles = CosmeticsManager.activeChatStylesOrNull() ?: return false
        return messages.any { CosmeticTextParser.hasPotentialPlayerMatch(it.content(), styles) }
    }

    @JvmStatic
    fun wrapMessageOrNull(message: GuiMessage, font: Font, maxWidth: Int): List<FormattedCharSequence>? {
        val styles = CosmeticsManager.activeChatStylesOrNull() ?: return null
        val content = message.content()
        val preparedText = prepareChatFormattedText(content)
        val chars = CosmeticTextParser.flattenLogical(preparedText)
        if (chars.isEmpty()) return null

        val [plainText, offsets] = CosmeticTextParser.buildPlainTextAndOffsets(chars)
        val chatBodyStartUtf16 = CosmeticTextParser.findChatBodyStartUtf16(plainText)
        val matches = CosmeticTextParser.findAllPlayerMatches(
            chars,
            plainText,
            offsets,
            styles,
            isChatLine = true,
            precomputedChatBodyStartUtf16 = chatBodyStartUtf16,
            hasPrecomputedChatHeader = true
        )
        if (matches.isEmpty()) return null

        val boldOverrides = BooleanArray(chars.size) { chars[it].style.isBold }
        var hasWidthChange = false
        for (match in matches) {
            for (seg in match.segments) {
                for (idx in seg.range) {
                    if (boldOverrides[idx] != seg.bold) {
                        boldOverrides[idx] = seg.bold
                        hasWidthChange = true
                    }
                }
            }
            for (group in match.customGroups) {
                for (seg in group.segments) {
                    for (idx in seg.range) {
                        if (boldOverrides[idx] != seg.bold) {
                            boldOverrides[idx] = seg.bold
                            hasWidthChange = true
                        }
                    }
                }
            }
        }

        val [prefixEmojis, suffixEmojis] = NameStyleFormatter.collectMatchEmojis(matches)
        if (!hasWidthChange && prefixEmojis.isEmpty() && suffixEmojis.isEmpty()) {
            return null
        }

        var effectiveWidth = maxWidth
        val tagIcon = message.tag()?.icon()
        if (tagIcon != null) {
            effectiveWidth -= tagIcon.width + 4 + 2
        }

        val widthProvider = (font.splitter as StringSplitterAccessor).`rfu$getWidthProvider`()
        val spaceWidth = widthProvider.getWidth(' '.code, Style.EMPTY)
        val charWidths = FloatArray(chars.size) { i ->
            val styled = chars[i]
            val measureStyle = if (boldOverrides[i] != styled.style.isBold) {
                styled.style.withBold(boldOverrides[i])
            } else {
                styled.style
            }
            var width = widthProvider.getWidth(styled.codePoint, measureStyle)
            prefixEmojis[i]?.let { width += emojiAdvance(it, widthProvider) + spaceWidth }
            suffixEmojis[i]?.let { width += spaceWidth + emojiAdvance(it, widthProvider) }
            width
        }

        val chatBodyStartIndex = chatBodyStartUtf16?.let { utf16Pos ->
            val found = offsets.binarySearch(utf16Pos)
            if (found >= 0) found else -found - 1
        }

        return wrapLines(chars, charWidths, effectiveWidth, chatBodyStartIndex)
    }

    @JvmStatic
    fun trackVanillaLines(lines: List<FormattedCharSequence>) {
        if (lines.size <= 1) return
        if (CosmeticsManager.activeChatStylesOrNull() == null) return
        if (!CosmeticTextParser.hasChatHeader(lines[0])) return
        for (i in 1 until lines.size) {
            bodyContinuationLines[lines[i]] = true
        }
    }

    @JvmStatic
    fun trackLine(line: FormattedCharSequence) {
        val styles = CosmeticsManager.activeChatStylesOrNull() ?: return
        val token = CosmeticsManager.currentCatalogToken
        if (scannedLines[line] === token) return

        val forceMention = isBodyContinuation(line)
        val hasMatch = CosmeticTextParser.hasPotentialPlayerMatch(line, styles) &&
            NameStyleFormatter.prepareCharSequence(line, styles, forceMention) != null
        scannedLines[line] = token
        if (hasMatch) {
            matchedLines[line] = token
        } else {
            matchedLines.remove(line)
        }
    }

    @JvmStatic
    fun isTrackedLine(line: FormattedCharSequence): Boolean {
        if (matchedLines.isEmpty()) return false
        if (CosmeticsManager.activeChatStylesOrNull() == null) return false
        return matchedLines[line] === CosmeticsManager.currentCatalogToken
    }

    @JvmStatic
    fun isBodyContinuation(line: FormattedCharSequence): Boolean {
        if (bodyContinuationLines.isEmpty()) return false
        return bodyContinuationLines.containsKey(line)
    }

    @JvmOverloads
    @JvmStatic
    fun styleLine(original: FormattedCharSequence, forceMention: Boolean = false): FormattedCharSequence {
        val styles = CosmeticsManager.activeChatStylesOrNull() ?: return original
        val token = CosmeticsManager.currentCatalogToken
        val cached = renderCache[original]
        if (cached != null && cached.token === token && cached.sourceKey == forceMention) {
            return cached.getOrRender()
        }

        val prepared = NameStyleFormatter.prepareCharSequence(original, styles, forceMention)
        val entry = when {
            prepared == null -> AnimatedRenderEntry.static(token, original, forceMention)
            prepared.isAnimated -> AnimatedRenderEntry.animated(token, forceMention) { nowMs -> prepared.render(nowMs) }
            else -> AnimatedRenderEntry.static(token, prepared.render(System.currentTimeMillis()), forceMention)
        }
        renderCache[original] = entry
        return entry.rendered
    }

    private fun wrapLines(
        chars: List<StyledCodePoint>,
        charWidths: FloatArray,
        maxWidth: Int,
        chatBodyStartIndex: Int?
    ): List<FormattedCharSequence> {
        val limit = maxOf(maxWidth.toFloat(), 1.0f)
        val lines = ArrayList<FormattedCharSequence>(4)
        var lineStart = 0
        var isContinuation = false
        var endedWithNewline = false

        fun emitLine(start: Int, end: Int, continuation: Boolean) {
            val sliceText = sliceToFormattedText(chars, start, end)
            val visual = EmojiFeature.measureRawText { Language.getInstance().getVisualOrder(sliceText) }
            val line = if (continuation) FormattedCharSequence.composite(WRAP_INDENT, visual) else visual
            if (chatBodyStartIndex != null && start >= chatBodyStartIndex && lines.isNotEmpty()) {
                bodyContinuationLines[line] = true
            }
            lines.add(line)
        }

        while (lineStart < chars.size) {
            var width = 0f
            var hadNonZeroWidthChar = false
            var lastSpace = -1
            var breakPos = -1
            var breakIsNewline = false
            var breakSkip = 0

            var i = lineStart
            while (i < chars.size) {
                val cp = chars[i].codePoint
                if (cp == '\n'.code) {
                    breakPos = i
                    breakIsNewline = true
                    breakSkip = 1
                    break
                }
                if (cp == ' '.code) {
                    lastSpace = i
                }
                val w = charWidths[i]
                width += w
                if (hadNonZeroWidthChar && width > limit) {
                    if (lastSpace != -1) {
                        breakPos = lastSpace
                        breakSkip = 1
                    } else {
                        breakPos = i
                        breakSkip = 0
                    }
                    break
                }
                if (w != 0f) hadNonZeroWidthChar = true
                i++
            }

            if (breakPos != -1) {
                emitLine(lineStart, breakPos, isContinuation)
                isContinuation = !breakIsNewline
                endedWithNewline = breakIsNewline
                lineStart = breakPos + breakSkip
            } else {
                emitLine(lineStart, chars.size, isContinuation)
                endedWithNewline = false
                break
            }
        }

        if (endedWithNewline) {
            lines.add(FormattedCharSequence.EMPTY)
        }

        if (lines.isEmpty()) {
            lines.add(FormattedCharSequence.EMPTY)
        }
        return lines
    }

    //~ if >=26.4 'visit(' -> 'visitUnbounded(' {
    private fun prepareChatFormattedText(content: Component): FormattedText {
        if (Minecraft.getInstance().options.chatColors().get()) {
            return EmojiFeature.replaceEmojisInText(content)
        }
        val collector = ComponentCollector()
        content.visitUnbounded({ style, str ->
            collector.append(FormattedText.of(ChatFormatting.stripFormatting(str) ?: str, style))
            Optional.empty<Unit>()
        }, Style.EMPTY)
        return EmojiFeature.replaceEmojisInText(collector.resultOrEmpty)
    }
    //~}

    private fun emojiAdvance(emoji: EmojiData, provider: StringSplitter.WidthProvider): Float {
        if (emoji.font != null) return provider.getWidth(0xFFFC, emoji.spriteStyle(Style.EMPTY))
        var advance = 0.0
        StringDecomposer.iterateFormatted(emoji.text, Style.EMPTY) { _, repStyle, cp ->
            advance += provider.getWidth(cp, repStyle).toDouble()
            true
        }
        return advance.toFloat()
    }

    private fun sliceToFormattedText(chars: List<StyledCodePoint>, start: Int, end: Int): FormattedText {
        if (start >= end) return FormattedText.EMPTY
        var runStyle = chars[start].style
        val buffer = StringBuilder(end - start)
        var parts: MutableList<FormattedText>? = null
        var singlePart: FormattedText? = null

        fun flushRun() {
            if (buffer.isEmpty()) return
            val part = FormattedText.of(buffer.toString(), runStyle)
            buffer.setLength(0)
            if (singlePart == null && parts == null) {
                singlePart = part
            } else {
                if (parts == null) {
                    parts = ArrayList(4)
                    parts.add(singlePart!!)
                    singlePart = null
                }
                parts.add(part)
            }
        }

        for (i in start until end) {
            val ch = chars[i]
            if (ch.style != runStyle) {
                flushRun()
                runStyle = ch.style
            }
            buffer.append(ch.text)
        }
        flushRun()
        return parts?.let { FormattedText.composite(it) } ?: singlePart ?: FormattedText.EMPTY
    }
}
