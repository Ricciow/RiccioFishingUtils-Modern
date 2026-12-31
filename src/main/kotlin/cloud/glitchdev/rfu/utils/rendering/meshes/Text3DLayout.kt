package cloud.glitchdev.rfu.utils.rendering.meshes

import cloud.glitchdev.rfu.config.categories.OtherSettings
import cloud.glitchdev.rfu.data.other.EmojiPreferences
import net.minecraft.client.gui.Font
import net.minecraft.network.chat.Component
import net.minecraft.util.FormattedCharSequence

internal class Text3DLayout(
    val lines: Array<FormattedCharSequence>,
    val xOffsets: FloatArray,
) {
    companion object {
        private const val CACHE_SIZE = 128
        private const val CACHE_MASK = CACHE_SIZE - 1

        private val cacheKeys = arrayOfNulls<String>(CACHE_SIZE)
        private val cacheValues = arrayOfNulls<Text3DLayout>(CACHE_SIZE)
        private var cachedFont: Font? = null
        private var cachedEmojiVersion: Long = Long.MIN_VALUE

        fun clearCache() {
            cacheKeys.fill(null)
            cacheValues.fill(null)
        }

        fun get(text: String, font: Font): Text3DLayout {
            val emojiVersion = if (OtherSettings.emojis) EmojiPreferences.disabledVersion else -1L
            if (font !== cachedFont || emojiVersion != cachedEmojiVersion) {
                clearCache()
                cachedFont = font
                cachedEmojiVersion = emojiVersion
            }
            val slot = text.hashCode() and CACHE_MASK
            if (cacheKeys[slot] == text) {
                return cacheValues[slot]!!
            }
            val layout = if ('\n' !in text && '\r' !in text) {
                val comp = Component.literal(text)
                Text3DLayout(
                    lines = arrayOf(comp.visualOrderText),
                    xOffsets = floatArrayOf(-font.width(comp) / 2f),
                )
            } else {
                val rawLines = text.lines()
                val offsets = FloatArray(rawLines.size)
                val sequences = Array(rawLines.size) { i ->
                    val comp = Component.literal(rawLines[i])
                    offsets[i] = -font.width(comp) / 2f
                    comp.visualOrderText
                }
                Text3DLayout(sequences, offsets)
            }
            cacheKeys[slot] = text
            cacheValues[slot] = layout
            return layout
        }
    }
}
