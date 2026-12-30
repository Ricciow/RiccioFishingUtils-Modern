package cloud.glitchdev.rfu.feature.other

import cloud.glitchdev.rfu.constants.text.EmojiData
import cloud.glitchdev.rfu.feature.other.EmojiFeature.EmojiMatch
import it.unimi.dsi.fastutil.chars.Char2ObjectOpenHashMap

/**
 * Single-pass index for matching emojis and custom triggers in text
 */
internal class EmojiMatcher private constructor(
    private val latin1Mask: ByteArray,
    private val colonRootAscii: Array<ColonTrieNode?>,
    private val colonRootNonAscii: Char2ObjectOpenHashMap<ColonTrieNode>?,
    private val minColonLength: Int,
    private val minTriggerLength: Int,
    private val latin1CustomTriggers: Array<Array<CompiledCustomTrigger>?>,
    private val nonLatin1CustomTriggers: Char2ObjectOpenHashMap<Array<CompiledCustomTrigger>>?,
    private val hasAnyTriggers: Boolean,
) {
    fun hasMatches(text: String): Boolean {
        if (!hasAnyTriggers || text.length < minTriggerLength) return false
        val len = text.length
        var i = 0
        while (i < len) {
            val c = text[i]
            val code = c.code
            if (code < 256) {
                val mask = latin1Mask[code].toInt()
                if (mask != 0) {
                    if ((mask and MASK_COLON) != 0 && matchColon(text, i, len) != null) return true
                    if ((mask and MASK_CUSTOM) != 0 && matchCustom(text, i, len, latin1CustomTriggers[code]!!) != null) return true
                }
            } else {
                val bucket = nonLatin1CustomTriggers?.get(c)
                if (bucket != null && matchCustom(text, i, len, bucket) != null) return true
            }
            i++
        }
        return false
    }

    fun findMatches(text: String): List<EmojiMatch> {
        if (!hasAnyTriggers || text.length < minTriggerLength) return emptyList()
        val len = text.length
        var matches: MutableList<EmojiMatch>? = null
        var i = 0
        while (i < len) {
            val c = text[i]
            val code = c.code
            if (code < 256) {
                val mask = latin1Mask[code].toInt()
                if (mask == 0) {
                    i++
                    continue
                }
                if ((mask and MASK_COLON) != 0) {
                    val colonHit = matchColon(text, i, len)
                    if (colonHit != null) {
                        val end = i + colonHit.triggerLength
                        if (matches == null) matches = ArrayList(2)
                        matches.add(EmojiMatch(i, end, colonHit.emoji!!))
                        i = end
                        continue
                    }
                }
                if ((mask and MASK_CUSTOM) != 0) {
                    val customHit = matchCustom(text, i, len, latin1CustomTriggers[code]!!)
                    if (customHit != null) {
                        val end = i + customHit.length
                        if (matches == null) matches = ArrayList(2)
                        matches.add(EmojiMatch(i, end, customHit.emoji))
                        i = end
                        continue
                    }
                }
                i++
            } else {
                val bucket = nonLatin1CustomTriggers?.get(c)
                if (bucket != null) {
                    val customHit = matchCustom(text, i, len, bucket)
                    if (customHit != null) {
                        val end = i + customHit.length
                        if (matches == null) matches = ArrayList(2)
                        matches.add(EmojiMatch(i, end, customHit.emoji))
                        i = end
                        continue
                    }
                }
                i++
            }
        }
        return matches ?: emptyList()
    }

    private fun matchColon(text: String, start: Int, len: Int): ColonTrieNode? {
        if (start + minColonLength > len) return null
        var j = start + 1
        val first = foldChar(text[j])
        var node = if (first.code < 128) {
            colonRootAscii[first.code]
        } else {
            colonRootNonAscii?.get(first)
        } ?: return null

        j++
        while (j < len) {
            val ch = text[j]
            if (ch == ':') {
                return if (node.emoji != null) node else null
            }
            node = node.next(foldChar(ch)) ?: return null
            j++
        }
        return null
    }

    private fun matchCustom(
        text: String,
        start: Int,
        len: Int,
        candidates: Array<CompiledCustomTrigger>,
    ): CompiledCustomTrigger? {
        for (trigger in candidates) {
            val triggerLen = trigger.length
            val end = start + triggerLen
            if (end > len) continue

            val lowerChars = trigger.lowerChars
            var k = 1
            var matched = true
            while (k < triggerLen) {
                if (foldChar(text[start + k]) != lowerChars[k]) {
                    matched = false
                    break
                }
                k++
            }
            if (!matched) continue

            val bounded = when {
                trigger.messageShortcut -> (start == 0 || text[start - 1].isWhitespace()) &&
                    (end == len || text[end].isWhitespace())
                trigger.wordOnly -> (start == 0 || !text[start - 1].isLetterOrDigit() || (start >= 2 && text[start - 2] == '§')) &&
                    (end == len || !text[end].isLetterOrDigit())
                else -> true
            }
            if (!bounded) continue

            val triggerOffset = trigger.triggerOffset
            if (triggerOffset >= 0) {
                val repStart = start - triggerOffset
                val replacement = trigger.replacement
                if (repStart >= 0 && text.regionMatches(repStart, replacement, 0, replacement.length, ignoreCase = true)) {
                    continue
                }
            }

            return trigger
        }
        return null
    }

    private class ColonTrieNode(
        var emoji: EmojiData? = null,
        var triggerLength: Int = 0,
    ) {
        private var keys: CharArray = EMPTY_CHARS
        private var children: Array<ColonTrieNode> = EMPTY_NODES

        fun next(foldedChar: Char): ColonTrieNode? {
            val k = keys
            val size = k.size
            if (size == 0) return null
            if (size <= 8) {
                for (idx in 0 until size) {
                    if (k[idx] == foldedChar) return children[idx]
                }
                return null
            }
            var low = 0
            var high = size - 1
            while (low <= high) {
                val mid = (low + high) ushr 1
                val midVal = k[mid]
                if (midVal < foldedChar) low = mid + 1
                else if (midVal > foldedChar) high = mid - 1
                else return children[mid]
            }
            return null
        }

        fun getOrPut(foldedChar: Char): ColonTrieNode {
            val k = keys
            var low = 0
            var high = k.size - 1
            while (low <= high) {
                val mid = (low + high) ushr 1
                val midVal = k[mid]
                if (midVal < foldedChar) low = mid + 1
                else if (midVal > foldedChar) high = mid - 1
                else return children[mid]
            }
            val insertAt = low
            val newNode = ColonTrieNode()
            val newKeys = CharArray(k.size + 1)
            val newChildren = arrayOfNulls<ColonTrieNode>(k.size + 1)
            System.arraycopy(k, 0, newKeys, 0, insertAt)
            System.arraycopy(k, insertAt, newKeys, insertAt + 1, k.size - insertAt)
            newKeys[insertAt] = foldedChar

            System.arraycopy(children, 0, newChildren, 0, insertAt)
            System.arraycopy(children, insertAt, newChildren, insertAt + 1, k.size - insertAt)
            newChildren[insertAt] = newNode

            keys = newKeys
            @Suppress("UNCHECKED_CAST")
            children = newChildren as Array<ColonTrieNode>
            return newNode
        }
    }

    private class CompiledCustomTrigger(
        val lowerChars: CharArray,
        val emoji: EmojiData,
        val wordOnly: Boolean,
        val messageShortcut: Boolean,
        val replacement: String,
        val triggerOffset: Int,
    ) {
        val length: Int get() = lowerChars.size
    }

    companion object {
        private const val MASK_COLON = 1
        private const val MASK_CUSTOM = 2

        private val EMPTY_CHARS = CharArray(0)
        private val EMPTY_NODES = emptyArray<ColonTrieNode>()

        private fun foldChar(c: Char): Char {
            val code = c.code
            if (code < 128) return if (code in 65..90) (code + 32).toChar() else c
            return c.uppercaseChar().lowercaseChar()
        }

        fun build(
            colonTriggers: Map<String, EmojiData>,
            customTriggers: Map<String, EmojiData>,
            isEnabled: (EmojiData) -> Boolean,
        ): EmojiMatcher {
            val latin1Mask = ByteArray(256)
            val colonRootAscii = arrayOfNulls<ColonTrieNode>(128)
            var colonRootNonAscii: Char2ObjectOpenHashMap<ColonTrieNode>? = null
            var minColonLength = Int.MAX_VALUE
            var hasColon = false

            for ((trigger, emoji) in colonTriggers) {
                if (!isEnabled(emoji)) continue
                if (trigger.length < 3 || trigger[0] != ':' || trigger[trigger.length - 1] != ':') continue
                val innerEnd = trigger.length - 1
                var valid = true
                for (idx in 1 until innerEnd) {
                    if (trigger[idx] == ':') {
                        valid = false
                        break
                    }
                }
                if (!valid) continue

                val first = foldChar(trigger[1])
                var node = if (first.code < 128) {
                    colonRootAscii[first.code] ?: ColonTrieNode().also { colonRootAscii[first.code] = it }
                } else {
                    val map = colonRootNonAscii ?: Char2ObjectOpenHashMap<ColonTrieNode>().also { colonRootNonAscii = it }
                    map.get(first) ?: ColonTrieNode().also { map.put(first, it) }
                }
                for (idx in 2 until innerEnd) {
                    node = node.getOrPut(foldChar(trigger[idx]))
                }
                node.emoji = emoji
                node.triggerLength = trigger.length
                if (trigger.length < minColonLength) minColonLength = trigger.length
                hasColon = true
            }

            if (hasColon) {
                latin1Mask[':'.code] = (latin1Mask[':'.code].toInt() or MASK_COLON).toByte()
            }

            val latin1Buckets = arrayOfNulls<MutableList<CompiledCustomTrigger>>(256)
            var nonLatin1Buckets: Char2ObjectOpenHashMap<MutableList<CompiledCustomTrigger>>? = null
            var minCustomLength = Int.MAX_VALUE
            var hasCustom = false

            for ([trigger, emoji] in customTriggers) {
                if (trigger.isEmpty() || !isEnabled(emoji)) continue
                if (trigger.length < minCustomLength) minCustomLength = trigger.length
                val lowerChars = CharArray(trigger.length) { idx -> foldChar(trigger[idx]) }
                val wordOnly = trigger.all { it.isLetterOrDigit() }
                val messageShortcut = emoji.messageReplacement != null && !trigger.equals(emoji.messageReplacement, ignoreCase = true)
                val replacement = emoji.textReplacement.orEmpty()
                val triggerOffset = replacement.indexOf(trigger, ignoreCase = true)
                val compiled = CompiledCustomTrigger(
                    lowerChars = lowerChars,
                    emoji = emoji,
                    wordOnly = wordOnly,
                    messageShortcut = messageShortcut,
                    replacement = replacement,
                    triggerOffset = triggerOffset,
                )

                val firstFolded = lowerChars[0]
                if (firstFolded.code < 256) {
                    for (code in 0 until 256) {
                        if (foldChar(code.toChar()) == firstFolded) {
                            val list = latin1Buckets[code] ?: ArrayList<CompiledCustomTrigger>(2).also { latin1Buckets[code] = it }
                            list.add(compiled)
                            latin1Mask[code] = (latin1Mask[code].toInt() or MASK_CUSTOM).toByte()
                        }
                    }
                } else {
                    val map = nonLatin1Buckets ?: Char2ObjectOpenHashMap<MutableList<CompiledCustomTrigger>>().also { nonLatin1Buckets = it }
                    (map.get(firstFolded) ?: ArrayList<CompiledCustomTrigger>(2).also { map.put(firstFolded, it) }).add(compiled)
                    val upper = firstFolded.uppercaseChar()
                    if (upper != firstFolded && upper.code >= 256) {
                        (map.get(upper) ?: ArrayList<CompiledCustomTrigger>(2).also { map.put(upper, it) }).add(compiled)
                    }
                }
                hasCustom = true
            }

            val latin1CustomTriggers = Array<Array<CompiledCustomTrigger>?>(256) { code ->
                latin1Buckets[code]?.toTypedArray()
            }
            val nonLatin1CustomTriggers = nonLatin1Buckets?.let { buckets ->
                Char2ObjectOpenHashMap<Array<CompiledCustomTrigger>>(buckets.size).apply {
                    buckets.char2ObjectEntrySet().forEach { entry ->
                        put(entry.charKey, entry.value.toTypedArray())
                    }
                }
            }

            return EmojiMatcher(
                latin1Mask = latin1Mask,
                colonRootAscii = colonRootAscii,
                colonRootNonAscii = colonRootNonAscii,
                minColonLength = minColonLength,
                minTriggerLength = minOf(minColonLength, minCustomLength),
                latin1CustomTriggers = latin1CustomTriggers,
                nonLatin1CustomTriggers = nonLatin1CustomTriggers,
                hasAnyTriggers = hasColon || hasCustom,
            )
        }
    }
}
