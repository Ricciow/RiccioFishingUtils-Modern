package cloud.glitchdev.rfu.feature.cosmetics

import cloud.glitchdev.rfu.mixin.CustomDataAccessor
import cloud.glitchdev.rfu.model.cosmetics.NameStyle
import com.google.common.collect.MapMaker
import net.minecraft.core.component.DataComponentGetter
import net.minecraft.core.component.DataComponents
import net.minecraft.nbt.CompoundTag
import net.minecraft.nbt.StringTag
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.FormattedText
import java.util.Optional

object ItemLoreCosmetics {
    private const val MAX_USERNAME_LENGTH = 16
    private const val NBT_KEY_EXTRA_ATTRIBUTES = "ExtraAttributes"
    private const val NBT_KEY_PLAYER = "player"
    private const val NBT_KEY_RECIPIENT = "recipient_name"
    private const val PREFIX_PURCHASED_BY = "Purchased by:"
    private const val PREFIX_EARNED_BY = "Earned by:"

    private val STOP_SIGNAL: Optional<Unit> = Optional.of(Unit)
    private val loreCache: MutableMap<List<Component>, AnimatedRenderEntry<List<Component>?>> =
        MapMaker().weakKeys().makeMap()

    internal fun clearCaches() {
        loreCache.clear()
    }

    @JvmStatic
    fun styleLoreLines(lines: List<Component>, item: DataComponentGetter): List<Component> {
        if (lines.isEmpty()) return lines
        val styles = CosmeticsManager.activeChatStylesOrNull() ?: return lines
        val customData = item[DataComponents.CUSTOM_DATA] ?: return lines
        if (customData.isEmpty) return lines

        @Suppress("CAST_NEVER_SUCCEEDS")
        val rootTag = (customData as CustomDataAccessor).`rfu$getTag`()
        val extraAttributes = rootTag.get(NBT_KEY_EXTRA_ATTRIBUTES) as? CompoundTag
        val playerRaw = readNbtString(rootTag, extraAttributes, NBT_KEY_PLAYER)
        val recipientRaw = readNbtString(rootTag, extraAttributes, NBT_KEY_RECIPIENT)
        if (playerRaw == null && recipientRaw == null) return lines

        val token = CosmeticsManager.currentCatalogToken
        val cached = loreCache[lines]
        if (cached != null && cached.token === token && cached.sourceKey === customData) {
            return cached.getOrRender() ?: lines
        }

        val playerTarget = playerRaw?.let { resolveStoredTarget(it, styles) }
        val recipientTarget = recipientRaw?.let { resolveStoredTarget(it, styles) }
        if (playerTarget == null && recipientTarget == null) {
            loreCache[lines] = AnimatedRenderEntry.static(token, null, customData)
            return lines
        }

        val matcher = AttributionLineMatcher(playerTarget, recipientTarget)
        var firstIdx = -1
        var firstPrepared: NameStyleFormatter.PreparedComponent? = null
        var extraIndices: MutableList<Int>? = null
        var extraPrepared: MutableList<NameStyleFormatter.PreparedComponent>? = null
        var anyAnimated = false

        val lineCount = lines.size
        for (i in 0 until lineCount) {
            val line = lines[i]
            val prepared = matcher.matchAndPrepare(line) ?: continue
            if (prepared.isAnimated) anyAnimated = true
            if (firstIdx == -1) {
                firstIdx = i
                firstPrepared = prepared
            } else {
                if (extraIndices == null) {
                    extraIndices = ArrayList(2)
                    extraPrepared = ArrayList(2)
                    extraIndices.add(firstIdx)
                    extraPrepared.add(firstPrepared!!)
                }
                extraIndices.add(i)
                extraPrepared!!.add(prepared)
            }
        }

        if (firstIdx == -1) {
            loreCache[lines] = AnimatedRenderEntry.static(token, null, customData)
            return lines
        }

        val indices: IntArray
        val preparedArray: Array<NameStyleFormatter.PreparedComponent>
        if (extraIndices == null) {
            indices = intArrayOf(firstIdx)
            preparedArray = arrayOf(firstPrepared!!)
        } else {
            indices = IntArray(extraIndices.size) { extraIndices[it] }
            preparedArray = extraPrepared!!.toTypedArray()
        }

        val baseLines = Array<Component>(lineCount) { lines[it] }
        val entry = if (anyAnimated) {
            AnimatedRenderEntry.animated<List<Component>?>(token, customData) { nowMs ->
                renderSnapshot(baseLines, indices, preparedArray, nowMs)
            }
        } else {
            val nowMs = System.currentTimeMillis()
            for (k in indices.indices) {
                baseLines[indices[k]] = preparedArray[k].render(nowMs)
            }
            AnimatedRenderEntry.static<List<Component>?>(token, baseLines.asList(), customData)
        }
        loreCache[lines] = entry
        return entry.rendered ?: lines
    }

    private fun renderSnapshot(
        baseLines: Array<Component>,
        indices: IntArray,
        prepared: Array<NameStyleFormatter.PreparedComponent>,
        nowMs: Long
    ): List<Component> {
        val copy = baseLines.copyOf()
        for (k in indices.indices) {
            copy[indices[k]] = prepared[k].render(nowMs)
        }
        return copy.asList()
    }

    private fun readNbtString(root: CompoundTag, extra: CompoundTag?, key: String): String? {
        val fromExtra = (extra?.get(key) as? StringTag)?.value()
        if (fromExtra != null) return fromExtra
        return (root.get(key) as? StringTag)?.value()
    }

    private fun resolveStoredTarget(
        raw: String,
        styles: Map<String, Pair<String, NameStyle>>
    ): StoredTarget? {
        val usernameLower = extractTrailingUsernameLower(raw) ?: return null
        val style = styles[usernameLower]?.second ?: return null
        return StoredTarget(usernameLower, style)
    }

    private fun extractTrailingUsernameLower(raw: String): String? {
        val len = raw.length
        var i = 0
        var tokenStart = -1
        var tokenEnd = -1
        var tokenValid = false
        var tokenLen = 0
        var sawCodeInToken = false
        var tokenNeedsCopy = false
        var inWhitespace = true

        while (i < len) {
            val c = raw[i]
            if (c == '\u00A7' && i + 1 < len && isFormattingCodeChar(raw[i + 1])) {
                if (!inWhitespace) sawCodeInToken = true
                i += 2
                continue
            }
            if (c.isWhitespace()) {
                inWhitespace = true
                i++
                continue
            }
            if (inWhitespace) {
                inWhitespace = false
                tokenStart = i
                tokenEnd = i + 1
                sawCodeInToken = false
                if (isUsernameChar(c)) {
                    tokenValid = true
                    tokenLen = 1
                    tokenNeedsCopy = c in 'A'..'Z'
                } else {
                    tokenValid = false
                    tokenLen = 0
                    tokenNeedsCopy = false
                }
            } else {
                tokenEnd = i + 1
                if (tokenValid) {
                    if (isUsernameChar(c) && tokenLen < MAX_USERNAME_LENGTH) {
                        tokenLen++
                        if (sawCodeInToken || c in 'A'..'Z') tokenNeedsCopy = true
                    } else {
                        tokenValid = false
                    }
                }
            }
            i++
        }

        if (!tokenValid || tokenLen == 0) return null
        if (!tokenNeedsCopy) return raw.substring(tokenStart, tokenEnd)

        val chars = CharArray(tokenLen)
        var out = 0
        var j = tokenStart
        while (j < tokenEnd) {
            val c = raw[j]
            if (c == '\u00A7' && j + 1 < len && isFormattingCodeChar(raw[j + 1])) {
                j += 2
                continue
            }
            chars[out++] = if (c in 'A'..'Z') (c.code + 32).toChar() else c
            j++
        }
        return String(chars)
    }

    private fun isUsernameChar(c: Char): Boolean =
        c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == '_'

    private fun isFormattingCodeChar(c: Char): Boolean =
        c in '0'..'9' || c in 'a'..'f' || c in 'k'..'o' || c == 'r' ||
            c in 'A'..'F' || c in 'K'..'O' || c == 'R'

    private fun matchesLowercase(chars: CharArray, len: Int, targetLower: String): Boolean {
        if (len != targetLower.length) return false
        for (i in 0 until len) {
            val c = chars[i]
            val lower = if (c in 'A'..'Z') (c.code + 32).toChar() else c
            if (lower != targetLower[i]) return false
        }
        return true
    }

    private class StoredTarget(val usernameLower: String, val style: NameStyle)

    private class AttributionLineMatcher(
        private val playerTarget: StoredTarget?,
        private val recipientTarget: StoredTarget?
    ) : FormattedText.ContentConsumer<Unit> {
        private var state = STATE_LEADING
        private var expectedPrefix = ""
        private var prefixPos = 0
        private var matchedTarget: StoredTarget? = null
        private var pendingSection = false
        private var inWhitespace = true
        private var tokenValid = false
        private var tokenLen = 0
        private val tokenChars = CharArray(MAX_USERNAME_LENGTH)

        //~ if >=26.4 'visit(' -> 'visitUnbounded(' {
        fun matchAndPrepare(line: Component): NameStyleFormatter.PreparedComponent? {
            state = STATE_LEADING
            expectedPrefix = ""
            prefixPos = 0
            matchedTarget = null
            pendingSection = false
            inWhitespace = true
            tokenValid = false
            tokenLen = 0

            line.visitUnbounded(this)
            if (pendingSection) {
                pendingSection = false
                feedChar('\u00A7')
            }
            if (state != STATE_TAIL || !tokenValid || tokenLen == 0) return null
            val target = matchedTarget ?: return null
            if (!matchesLowercase(tokenChars, tokenLen, target.usernameLower)) return null
            val visibleName = String(tokenChars, 0, tokenLen)
            return NameStyleFormatter.prepareNameTag(line, visibleName, target.style)
        }
        //~}

        override fun accept(chunk: String): Optional<Unit> {
            val len = chunk.length
            var i = 0
            while (i < len) {
                val c = chunk[i]
                if (pendingSection) {
                    pendingSection = false
                    if (isFormattingCodeChar(c)) {
                        i++
                        continue
                    }
                    if (!feedChar('\u00A7')) return STOP_SIGNAL
                }
                if (c == '\u00A7') {
                    if (i + 1 < len) {
                        if (isFormattingCodeChar(chunk[i + 1])) {
                            i += 2
                            continue
                        }
                    } else {
                        pendingSection = true
                        i++
                        continue
                    }
                }
                if (!feedChar(c)) return STOP_SIGNAL
                i++
            }
            return Optional.empty()
        }

        private fun feedChar(c: Char): Boolean {
            when (state) {
                STATE_LEADING -> {
                    if (c.isWhitespace()) return true
                    if (c == 'P' && playerTarget != null) {
                        expectedPrefix = PREFIX_PURCHASED_BY
                        matchedTarget = playerTarget
                        prefixPos = 1
                        state = STATE_PREFIX
                        return true
                    }
                    if (c == 'E' && recipientTarget != null) {
                        expectedPrefix = PREFIX_EARNED_BY
                        matchedTarget = recipientTarget
                        prefixPos = 1
                        state = STATE_PREFIX
                        return true
                    }
                    state = STATE_FAILED
                    return false
                }
                STATE_PREFIX -> {
                    if (c != expectedPrefix[prefixPos]) {
                        state = STATE_FAILED
                        return false
                    }
                    prefixPos++
                    if (prefixPos == expectedPrefix.length) {
                        state = STATE_TAIL
                        inWhitespace = true
                        tokenValid = false
                        tokenLen = 0
                    }
                    return true
                }
                STATE_TAIL -> {
                    if (c.isWhitespace()) {
                        inWhitespace = true
                    } else if (inWhitespace) {
                        inWhitespace = false
                        if (isUsernameChar(c)) {
                            tokenValid = true
                            tokenChars[0] = c
                            tokenLen = 1
                        } else {
                            tokenValid = false
                            tokenLen = 0
                        }
                    } else if (tokenValid) {
                        if (isUsernameChar(c) && tokenLen < MAX_USERNAME_LENGTH) {
                            tokenChars[tokenLen++] = c
                        } else {
                            tokenValid = false
                        }
                    }
                    return true
                }
                else -> return false
            }
        }

        companion object {
            private const val STATE_LEADING = 0
            private const val STATE_PREFIX = 1
            private const val STATE_TAIL = 2
            private const val STATE_FAILED = 3
        }
    }
}
