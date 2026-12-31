package cloud.glitchdev.rfu.feature.other

import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.config.categories.OtherSettings
import cloud.glitchdev.rfu.constants.text.Emoji
import cloud.glitchdev.rfu.constants.text.EmojiData
import cloud.glitchdev.rfu.data.other.EmojiPreferences
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.chat.registerModifyChatEvent
import cloud.glitchdev.rfu.events.managers.chat.registerModifyCommandEvent
import cloud.glitchdev.rfu.feature.Feature
import cloud.glitchdev.rfu.feature.RFUFeature
import net.minecraft.client.StringSplitter
import net.minecraft.client.gui.Font
import net.minecraft.network.chat.FormattedText
import net.minecraft.network.chat.Style
import net.minecraft.util.FormattedCharSequence
import net.minecraft.util.FormattedCharSink
import net.minecraft.util.StringDecomposer
import net.minecraft.util.StringUtil
import java.util.Optional
import java.util.concurrent.atomic.AtomicInteger
import java.util.function.Supplier

@RFUFeature
object EmojiFeature : Feature {
    private const val CACHE_SIZE = 512
    private const val CACHE_MASK = CACHE_SIZE - 1
    private const val MAX_CACHED_TEXT_LENGTH = 256

    private class VersionedMatcher(val version: Long, val matcher: EmojiMatcher) {
        private val cacheKeys = arrayOfNulls<String>(CACHE_SIZE)
        private val cacheValues = arrayOfNulls<List<EmojiMatch>>(CACHE_SIZE)

        fun findMatchesCached(text: String): List<EmojiMatch> {
            if (!mc.isSameThread || text.length > MAX_CACHED_TEXT_LENGTH) {
                return matcher.findMatches(text)
            }
            val slot = text.hashCode() and CACHE_MASK
            if (cacheKeys[slot] == text) {
                return cacheValues[slot]!!
            }
            val result = matcher.findMatches(text)
            cacheKeys[slot] = text
            cacheValues[slot] = result
            return result
        }

        fun hasMatchesCached(text: String): Boolean {
            if (!mc.isSameThread || text.length > MAX_CACHED_TEXT_LENGTH) {
                return matcher.hasMatches(text)
            }
            return findMatchesCached(text).isNotEmpty()
        }
    }

    private val rawMeasurementActive = AtomicInteger(0)
    private val rawMeasurementDepth = ThreadLocal.withInitial { 0 }
    private val chatEmojiTaggingActive = AtomicInteger(0)
    private val chatEmojiTaggingDepth = ThreadLocal.withInitial { 0 }
    private val colonTriggers = Emoji.COLON_TRIGGERS.mapKeys { it.key.lowercase() }
    private val otherTriggers = Emoji.CUSTOM_TRIGGERS.mapKeys { it.key.lowercase() }
    @Volatile
    private var matcherSnapshot: VersionedMatcher? = null
    private val matcherLock = Any()
    private val outgoingTrigger = Emoji.MESSAGE_REPLACEMENTS.keys
        .sortedByDescending { it.length }
        .joinToString("|") { trigger ->
            val literal = Regex.escape(trigger)
            if (trigger.startsWith(':') && trigger.endsWith(':')) literal else "(?<!\\S)$literal(?!\\S)"
        }
        .takeIf { it.isNotEmpty() }
        ?.toRegex(RegexOption.IGNORE_CASE)

    private val singleArgChatCommands = setOf(
        "ac", "achat", "allchat",
        "pc", "pchat", "partychat",
        "gc", "gchat", "guildchat",
        "oc", "ochat", "officerchat",
        "cc", "cchat", "coopchat",
        "r", "reply", "shout",
    )
    private val whisperCommands = setOf("msg", "w", "tell", "message", "whisper")
    private val subChatCommands = setOf("g", "guild", "p", "party", "co", "coop")

    override fun onInitialize(scope: EventScope) {
        scope.registerModifyChatEvent { message ->
            if (!OtherSettings.emojis) return@registerModifyChatEvent message
            recordOutgoingUsage(message)
            val expanded = expandOutgoing(message)
            if (isValidOutgoingMessage(expanded)) expanded else message
        }

        scope.registerModifyCommandEvent { command ->
            if (!OtherSettings.emojis) return@registerModifyCommandEvent command
            val messageStart = chatCommandMessageStart(command) ?: return@registerModifyCommandEvent command
            val messagePart = command.substring(messageStart)
            recordOutgoingUsage(messagePart)
            val expanded = command.substring(0, messageStart) + expandOutgoing(messagePart)
            if (isValidOutgoingMessage(expanded)) expanded else command
        }
    }

    private fun recordOutgoingUsage(text: String) {
        val matches = findEmojiMatches(text)
        if (matches.isEmpty()) return
        EmojiPreferences.recordUsage(matches.map { it.emoji })
    }

    private fun isValidOutgoingMessage(message: String): Boolean =
        StringUtil.trimChatMessage(message) == message && message.all { StringUtil.isAllowedChatCharacter(it.code) }

    @JvmStatic
    fun isMeasuringRawText(): Boolean = rawMeasurementActive.get() > 0 && rawMeasurementDepth.get() > 0

    @JvmStatic
    fun <T> measureRawText(block: Supplier<T>): T {
        rawMeasurementActive.incrementAndGet()
        val depth = rawMeasurementDepth.get()
        rawMeasurementDepth.set(depth + 1)
        return try {
            block.get()
        } finally {
            if (depth == 0) rawMeasurementDepth.remove() else rawMeasurementDepth.set(depth)
            rawMeasurementActive.decrementAndGet()
        }
    }

    @JvmStatic
    fun isTaggingChatEmojis(): Boolean = chatEmojiTaggingActive.get() > 0 && chatEmojiTaggingDepth.get() > 0

    @JvmStatic
    fun <T> withChatEmojiTagging(block: Supplier<T>): T {
        chatEmojiTaggingActive.incrementAndGet()
        val depth = chatEmojiTaggingDepth.get()
        chatEmojiTaggingDepth.set(depth + 1)
        return try {
            block.get()
        } finally {
            if (depth == 0) chatEmojiTaggingDepth.remove() else chatEmojiTaggingDepth.set(depth)
            chatEmojiTaggingActive.decrementAndGet()
        }
    }

    private fun expandOutgoing(message: String): String {
        return outgoingTrigger?.replace(message) { match ->
            Emoji.MESSAGE_REPLACEMENTS[match.value.lowercase()]
                ?.takeIf(EmojiPreferences::isEnabled)
                ?.takeIf(EmojiPreferences::isMessageReplacementEnabled)
                ?.messageReplacement ?: match.value
        } ?: message
    }

    private fun chatCommandMessageStart(command: String): Int? {
        val firstSpace = command.indexOf(' ')
        if (firstSpace <= 0) return null
        val name = command.substring(0, firstSpace).lowercase()
        val firstArgStart = command.indexOfFirstAfter(firstSpace) { it != ' ' } ?: return null
        if (name in singleArgChatCommands) return firstArgStart

        if (name in whisperCommands || name in subChatCommands) {
            val secondSpace = command.indexOf(' ', firstArgStart)
            if (secondSpace == -1) return null
            if (name in subChatCommands && !command.substring(firstArgStart, secondSpace).equals("chat", ignoreCase = true)) {
                return null
            }
            return command.indexOfFirstAfter(secondSpace) { it != ' ' }
        }
        return null
    }

    private inline fun String.indexOfFirstAfter(startIndex: Int, predicate: (Char) -> Boolean): Int? {
        for (i in startIndex until length) {
            if (predicate(this[i])) return i
        }
        return null
    }

    private fun currentVersionedMatcher(): VersionedMatcher {
        val version = EmojiPreferences.disabledVersion
        val current = matcherSnapshot
        if (current != null && current.version == version) return current
        return synchronized(matcherLock) {
            val latestVersion = EmojiPreferences.disabledVersion
            val latest = matcherSnapshot
            if (latest != null && latest.version == latestVersion) {
                latest
            } else {
                val rebuilt = VersionedMatcher(
                    latestVersion,
                    EmojiMatcher.build(colonTriggers, otherTriggers, EmojiPreferences::isEnabled),
                )
                matcherSnapshot = rebuilt
                rebuilt
            }
        }
    }

    @JvmStatic
    fun hasEmojis(text: String): Boolean {
        if (!OtherSettings.emojis || isMeasuringRawText()) return false
        return currentVersionedMatcher().hasMatchesCached(text)
    }

    data class EmojiMatch(val start: Int, val end: Int, val emoji: EmojiData)

    fun findEmojiMatches(text: String): List<EmojiMatch> {
        if (!OtherSettings.emojis || isMeasuringRawText()) return emptyList()
        return currentVersionedMatcher().findMatchesCached(text)
    }

    internal data class StyledChar(val start: Int, val end: Int, val style: Style, val codepoint: Int)

    internal fun readChars(text: String, style: Style, formatted: Boolean): List<StyledChar> {
        val chars = mutableListOf<StyledChar>()
        val sink = FormattedCharSink { index, charStyle, codepoint ->
            chars.add(StyledChar(index, index + Character.charCount(codepoint), charStyle, codepoint))
            true
        }
        if (formatted) StringDecomposer.iterateFormatted(text, style, sink)
        else StringDecomposer.iterate(text, style, sink)
        return chars
    }

    internal fun replaceChars(chars: List<StyledChar>, matches: List<EmojiMatch>): List<StyledChar> {
        val result = mutableListOf<StyledChar>()
        var index = 0
        for ((val start, val end, val emoji) in matches) {
            while (index < chars.size && chars[index].start < start) result.add(chars[index++])
            val style = chars[index].style
            if (emoji.font != null) {
                result.add(StyledChar(start, end, emoji.spriteStyle(style), 0xFFFC))
            } else {
                StringDecomposer.iterateFormatted(emoji.text, style) { _, replacementStyle, codepoint ->
                    result.add(StyledChar(start, end, replacementStyle, codepoint))
                    true
                }
            }
            while (index < chars.size && chars[index].start < end) index++
        }
        result.addAll(chars.subList(index, chars.size))
        return result
    }

    private fun sequence(chars: List<StyledChar>): FormattedCharSequence = FormattedCharSequence { sink ->
        var index = 0
        for (char in chars) {
            if (!sink.accept(index, char.style, char.codepoint)) return@FormattedCharSequence false
            index += Character.charCount(char.codepoint)
        }
        true
    }

    private interface ReplacedFormattedText : FormattedText

    //~ if >=26.4 'visit(' -> 'visitUnbounded(' {
    private class LazyEmojiFormattedText(private val delegate: FormattedText) : ReplacedFormattedText {
        override fun <T : Any> visitUnbounded(output: FormattedText.ContentConsumer<T>): Optional<T> = delegate.visitUnbounded(output)

        override fun <T : Any> visitUnbounded(output: FormattedText.StyledContentConsumer<T>, parentStyle: Style): Optional<T> =
            delegate.visitUnbounded({ style, contents ->
                val matches = findEmojiMatches(contents)
                if (matches.isEmpty()) output.accept(style, contents)
                else emitReplacedRuns(contents, style, matches, output)
            }, parentStyle)
    }

    private class MatchedStringFormattedText(
        private val text: String,
        private val matches: List<EmojiMatch>,
    ) : ReplacedFormattedText {
        override fun <T : Any> visitUnbounded(output: FormattedText.ContentConsumer<T>): Optional<T> = output.accept(text)

        override fun <T : Any> visitUnbounded(output: FormattedText.StyledContentConsumer<T>, parentStyle: Style): Optional<T> =
            emitReplacedRuns(text, parentStyle, matches, output)
    }
    //~}

    private fun iterateReplacedFormatted(
        text: String,
        style: Style,
        matches: List<EmojiMatch>,
        sink: FormattedCharSink,
        tagChatEmojis: Boolean = false,
    ): Boolean {
        var matchIdx = 0
        var emittedMatchIdx = -1
        var outIndex = 0
        val matchCount = matches.size
        return StringDecomposer.iterateFormatted(text, style) { index, charStyle, codepoint ->
            while (matchIdx < matchCount && matches[matchIdx].end <= index) matchIdx++
            if (matchIdx < matchCount && index >= matches[matchIdx].start) {
                if (emittedMatchIdx != matchIdx) {
                    emittedMatchIdx = matchIdx
                    val emoji = matches[matchIdx].emoji
                    if (emoji.font != null) {
                        val spriteStyle = if (tagChatEmojis) emoji.chatSpriteStyle(charStyle) else emoji.spriteStyle(charStyle)
                        val accepted = sink.accept(outIndex, spriteStyle, 0xFFFC)
                        outIndex += 1
                        return@iterateFormatted accepted
                    } else {
                        val chatHover = if (tagChatEmojis && charStyle.hoverEvent == null) emoji.chatHoverEvent else null
                        return@iterateFormatted StringDecomposer.iterateFormatted(emoji.text, charStyle) { _, repStyle, cp ->
                            val finalStyle = if (chatHover != null && repStyle.hoverEvent == null) repStyle.withHoverEvent(chatHover) else repStyle
                            val accepted = sink.accept(outIndex, finalStyle, cp)
                            outIndex += Character.charCount(cp)
                            accepted
                        }
                    }
                }
                return@iterateFormatted true
            }
            val accepted = sink.accept(outIndex, charStyle, codepoint)
            outIndex += Character.charCount(codepoint)
            accepted
        }
    }

    private fun <T : Any> emitReplacedRuns(
        contents: String,
        style: Style,
        matches: List<EmojiMatch>,
        output: FormattedText.StyledContentConsumer<T>,
    ): Optional<T> {
        var currentStyle: Style? = null
        val run = StringBuilder(contents.length)
        var result = Optional.empty<T>()
        val tagChatEmojis = isTaggingChatEmojis()
        iterateReplacedFormatted(contents, style, matches, { _, charStyle, codepoint ->
            if (currentStyle != null && currentStyle != charStyle) {
                result = output.accept(currentStyle!!, run.toString())
                run.setLength(0)
                if (result.isPresent) return@iterateReplacedFormatted false
            }
            currentStyle = charStyle
            run.appendCodePoint(codepoint)
            true
        }, tagChatEmojis)
        val lastStyle = currentStyle
        if (result.isEmpty && lastStyle != null && run.isNotEmpty()) {
            result = output.accept(lastStyle, run.toString())
        }
        return result
    }

    /** Returns null when vanilla can render the original string unchanged. */
    @JvmStatic
    fun replaceEmojisInString(text: String, style: Style): FormattedCharSequence? {
        val matches = findEmojiMatches(text)
        if (matches.isEmpty()) return null
        return FormattedCharSequence { sink ->
            iterateReplacedFormatted(text, style, matches, sink)
        }
    }

    /** Returns an already-matched [FormattedText] for [FontMixin], avoiding a second scan in `ClientLanguage`. */
    @JvmStatic
    fun replaceEmojisInStringAsText(text: String): FormattedText? {
        val matches = findEmojiMatches(text)
        if (matches.isEmpty()) return null
        return MatchedStringFormattedText(text, matches)
    }

    /** Replace logical text before wrapping and bidi ordering; keep unstyled access to the original text. */
    @JvmStatic
    fun replaceEmojisInText(text: FormattedText): FormattedText {
        if (text is ReplacedFormattedText || !OtherSettings.emojis || isMeasuringRawText()) return text
        return LazyEmojiFormattedText(text)
    }

    /** Used for input formatters and callers that already supply a character sequence. */
    @JvmStatic
    fun replaceEmojisInCharSequence(input: FormattedCharSequence): FormattedCharSequence {
        if (!OtherSettings.emojis || isMeasuringRawText()) return input
        val chars = mutableListOf<StyledChar>()
        val text = StringBuilder()
        input.accept { _, style, codepoint ->
            val start = text.length
            text.appendCodePoint(codepoint)
            chars.add(StyledChar(start, text.length, style, codepoint))
            true
        }
        val matches = findEmojiMatches(text.toString())
        return if (matches.isEmpty()) input else sequence(replaceChars(chars, matches))
    }

    private fun emojiAdvance(emoji: EmojiData, style: Style, provider: StringSplitter.WidthProvider): Float {
        if (emoji.font != null) return provider.getWidth(0xFFFC, emoji.spriteStyle(style))
        var advance = 0.0
        StringDecomposer.iterateFormatted(emoji.text, style) { _, repStyle, cp ->
            advance += provider.getWidth(cp, repStyle).toDouble()
            true
        }
        return advance.toFloat()
    }

    /** Raw UTF-16 positions remain valid when an entire trigger occupies a single sprite cell. */
    @JvmStatic
    fun plainIndexAtWidth(text: String, width: Int, style: Style, provider: StringSplitter.WidthProvider, reverse: Boolean): Int? {
        val matches = findEmojiMatches(text)
        if (matches.isEmpty()) return null
        val len = text.length
        var remaining = width.toFloat()
        if (!reverse) {
            var pos = 0
            var matchIdx = 0
            val matchCount = matches.size
            while (pos < len) {
                if (matchIdx < matchCount && matches[matchIdx].start == pos) {
                    val match = matches[matchIdx++]
                    val advance = emojiAdvance(match.emoji, style, provider)
                    if (advance > remaining) break
                    remaining -= advance
                    pos = match.end
                } else {
                    val c = text[pos]
                    val cp: Int
                    val charLen: Int
                    if (Character.isHighSurrogate(c) && pos + 1 < len && Character.isLowSurrogate(text[pos + 1])) {
                        cp = Character.toCodePoint(c, text[pos + 1])
                        charLen = 2
                    } else if (Character.isSurrogate(c)) {
                        cp = 0xFFFD
                        charLen = 1
                    } else {
                        cp = c.code
                        charLen = 1
                    }
                    val advance = provider.getWidth(cp, style)
                    if (advance > remaining) break
                    remaining -= advance
                    pos += charLen
                }
            }
            return pos
        } else {
            var pos = len
            var matchIdx = matches.size - 1
            while (pos > 0) {
                if (matchIdx >= 0 && matches[matchIdx].end == pos) {
                    val match = matches[matchIdx--]
                    val advance = emojiAdvance(match.emoji, style, provider)
                    if (advance > remaining) break
                    remaining -= advance
                    pos = match.start
                } else {
                    val c = text[pos - 1]
                    val cp: Int
                    val charLen: Int
                    if (Character.isLowSurrogate(c) && pos - 2 >= 0 && Character.isHighSurrogate(text[pos - 2])) {
                        cp = Character.toCodePoint(text[pos - 2], c)
                        charLen = 2
                    } else if (Character.isSurrogate(c)) {
                        cp = 0xFFFD
                        charLen = 1
                    } else {
                        cp = c.code
                        charLen = 1
                    }
                    val advance = provider.getWidth(cp, style)
                    if (advance > remaining) break
                    remaining -= advance
                    pos -= charLen
                }
            }
            return pos
        }
    }

    @JvmStatic
    fun snapToEmojiBoundary(text: String?, pos: Int, preferEnd: Boolean): Int {
        if (text == null) return pos
        val match = findEmojiMatches(text).firstOrNull { pos in (it.start + 1)..<it.end } ?: return pos
        return if (preferEnd) match.end else match.start
    }

    @JvmStatic
    fun getClickedRawPosition(font: Font, displayed: String, positionInText: Int): Int =
        getClickedRawPosition(font, displayed, positionInText.toFloat())

    fun getClickedRawPosition(font: Font, displayed: String, positionInText: Float): Int {
        if (positionInText <= 0) return 0
        val matches = findEmojiMatches(displayed)
        if (matches.isEmpty()) return font.plainSubstrByWidth(displayed, positionInText.toInt()).length
        val len = displayed.length
        var x = 0f
        var pos = 0
        var matchIdx = 0
        val matchCount = matches.size
        while (pos < len) {
            val end: Int
            val advance: Int
            if (matchIdx < matchCount && matches[matchIdx].start == pos) {
                val match = matches[matchIdx++]
                end = match.end
                val emoji = match.emoji
                advance = if (emoji.font != null) {
                    val spriteStyle = emoji.spriteStyle(Style.EMPTY)
                    font.width(FormattedCharSequence { sink -> sink.accept(0, spriteStyle, 0xFFFC) })
                } else {
                    font.width(FormattedCharSequence { sink ->
                        StringDecomposer.iterateFormatted(emoji.text, Style.EMPTY, sink)
                    })
                }
            } else {
                val c = displayed[pos]
                val cp: Int
                val charLen: Int
                if (Character.isHighSurrogate(c) && pos + 1 < len && Character.isLowSurrogate(displayed[pos + 1])) {
                    cp = Character.toCodePoint(c, displayed[pos + 1])
                    charLen = 2
                } else if (Character.isSurrogate(c)) {
                    cp = 0xFFFD
                    charLen = 1
                } else {
                    cp = c.code
                    charLen = 1
                }
                end = pos + charLen
                advance = font.width(FormattedCharSequence { sink -> sink.accept(0, Style.EMPTY, cp) })
            }
            if (positionInText < x + advance / 2f) return pos
            if (positionInText <= x + advance) return end
            x += advance
            pos = end
        }
        return len
    }
}
