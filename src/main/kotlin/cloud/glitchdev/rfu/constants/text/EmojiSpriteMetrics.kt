package cloud.glitchdev.rfu.constants.text

import net.minecraft.client.renderer.texture.SpriteContents
import net.minecraft.client.renderer.texture.TextureAtlasSprite
import java.util.Collections
import java.util.WeakHashMap
import kotlin.math.roundToInt

data class EmojiSpriteMetrics(
    val minX: Int,
    val maxX: Int,
    val spriteWidth: Int,
    val spriteHeight: Int,
) {
    val opaqueWidth: Int get() = (maxX - minX).coerceAtLeast(0)

    fun visibleWidth(emoji: EmojiData): Float =
        if (spriteHeight > 0) opaqueWidth * emoji.height.toFloat() / spriteHeight else 0f

    fun advance(emoji: EmojiData): Int = visibleWidth(emoji).roundToInt() + 1

    fun offsetX(emoji: EmojiData): Float = ((advance(emoji) - 1) - visibleWidth(emoji)) / 2f

    fun u0(sprite: TextureAtlasSprite): Float =
        if (opaqueWidth > 0 && spriteWidth > 0) sprite.getU(minX.toFloat() / spriteWidth) else sprite.u0

    fun u1(sprite: TextureAtlasSprite): Float =
        if (opaqueWidth > 0 && spriteWidth > 0) sprite.getU(maxX.toFloat() / spriteWidth) else sprite.u0

    companion object {
        private val cache = Collections.synchronizedMap(WeakHashMap<SpriteContents, EmojiSpriteMetrics>())

        @JvmStatic
        fun of(contents: SpriteContents): EmojiSpriteMetrics = cache.computeIfAbsent(contents) { sprite ->
            val width = sprite.width()
            val height = sprite.height()
            var minX = width
            var maxX = 0
            for (x in 0 until width) {
                var opaque = false
                for (y in 0 until height) {
                    if (!sprite.isTransparent(0, x, y)) {
                        opaque = true
                        break
                    }
                }
                if (opaque) {
                    minX = x
                    break
                }
            }
            if (minX < width) {
                for (x in width - 1 downTo minX) {
                    var opaque = false
                    for (y in 0 until height) {
                        if (!sprite.isTransparent(0, x, y)) {
                            opaque = true
                            break
                        }
                    }
                    if (opaque) {
                        maxX = x + 1
                        break
                    }
                }
            }
            EmojiSpriteMetrics(minX, maxX, width, height)
        }
    }
}
