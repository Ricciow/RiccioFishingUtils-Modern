package cloud.glitchdev.rfu.gui.components.elementa

import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.constants.text.EmojiData
import cloud.glitchdev.rfu.constants.text.EmojiSpriteMetrics
import gg.essential.elementa.UIComponent
import gg.essential.elementa.dsl.basicWidthConstraint
import gg.essential.elementa.dsl.constrain
import gg.essential.elementa.dsl.pixels
import gg.essential.elementa.renderer.ElementaExtractor
import gg.essential.universal.UGraphics
import gg.essential.universal.render.UGpuSampler
import net.minecraft.client.renderer.texture.TextureAtlasSprite
import kotlin.math.roundToInt

/** An explicit atlas icon; text aliases and the emoji replacement toggle do not apply. */
class UIEmoji(
    private val emoji: EmojiData,
    scale: Float = 1f,
    private val includeSpacing: Boolean = false,
) : UIComponent() {
    private val font = requireNotNull(emoji.font)
    private var cachedSprite: TextureAtlasSprite? = null
    private var cachedWidth: Float = 0f

    init {
        constrain {
            width = basicWidthConstraint {
                val sprite = mc.atlasManager.getAtlasOrThrow(font.atlasId()).getSprite(font.spriteId())
                if (sprite !== cachedSprite) {
                    cachedSprite = sprite
                    val metrics = EmojiSpriteMetrics.of(sprite.contents())
                    cachedWidth = (if (includeSpacing) metrics.advance(emoji).toFloat() else metrics.visibleWidth(emoji)) * scale
                }
                cachedWidth
            }
            height = (8f * scale).pixels()
        }
    }

    override fun extractComponent(extractor: ElementaExtractor) {
        val atlas = mc.atlasManager.getAtlasOrThrow(font.atlasId())
        val sprite = atlas.getSprite(font.spriteId())
        val metrics = EmojiSpriteMetrics.of(sprite.contents())
        if (metrics.opaqueWidth == 0) return
        val scale = getHeight() / 8f
        val height = emoji.height * scale
        val width = metrics.visibleWidth(emoji) * scale
        val x = getLeft() + if (includeSpacing) metrics.offsetX(emoji) * scale else 0f
        val y = getTop() + (7 - emoji.ascent) * scale
        extractor.blit(
            (x * extractor.guiScale).roundToInt(), (y * extractor.guiScale).roundToInt(),
            ((x + width) * extractor.guiScale).roundToInt(), ((y + height) * extractor.guiScale).roundToInt(),
            metrics.u0(sprite), sprite.v0, metrics.u1(sprite), sprite.v1,
            //~ if >=26.4 'atlas.textureView' -> 'atlas.texture.textureView()' {
            UGraphics.getPlatformAdapter().textureView(atlas.texture.textureView()),
            //~}
            SAMPLER,
            textureContentImmutable = false, premultipliedAlpha = false, color = getColor(),
        )
    }

    companion object {
        private val SAMPLER = UGpuSampler(
            UGpuSampler.AddressMode.CLAMP_TO_EDGE, UGpuSampler.AddressMode.CLAMP_TO_EDGE,
            UGpuSampler.FilterMode.NEAREST, UGpuSampler.FilterMode.NEAREST, false,
        )
    }
}
