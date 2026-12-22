package cloud.glitchdev.rfu.gui.components.cosmetics

import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.gui.UIScheme
import cloud.glitchdev.rfu.gui.components.elementa.BoundingBoxConstraint
import cloud.glitchdev.rfu.utils.gui.setHidden
import gg.essential.elementa.components.UIContainer
import gg.essential.elementa.components.UIImage
import gg.essential.elementa.components.UIRoundedRectangle
import gg.essential.elementa.components.UIWrappedText
import gg.essential.elementa.constraints.CenterConstraint
import gg.essential.elementa.constraints.SiblingConstraint
import gg.essential.elementa.dsl.childOf
import gg.essential.elementa.dsl.constrain
import gg.essential.elementa.dsl.percent
import gg.essential.elementa.dsl.pixels
import gg.essential.elementa.dsl.toConstraint
import net.minecraft.resources.Identifier
import java.awt.Color
import java.awt.image.BufferedImage
import java.util.concurrent.CompletableFuture
import javax.imageio.ImageIO

class UILockOverlay(
    radius: Float = 4f,
    iconScale: Float = 2f,
    overlayColor: Color = UIScheme.cosmeticsLockOverlayBg
) : UIRoundedRectangle(radius) {
    companion object {
        private const val LOCK_RESOURCE_PATH = "/assets/minecraft/textures/gui/sprites/container/cartography_table/locked.png"
        private val LOCK_IDENTIFIER = Identifier.withDefaultNamespace("textures/gui/sprites/container/cartography_table/locked.png")
        private const val LOCK_NATIVE_WIDTH = 10f
        private const val LOCK_NATIVE_HEIGHT = 14f

        @Volatile
        private var cachedLockImage: BufferedImage? = null

        private fun loadLockImage(): CompletableFuture<BufferedImage> {
            cachedLockImage?.let { return CompletableFuture.completedFuture(it) }
            return CompletableFuture.supplyAsync {
                val fromResourceManager = runCatching {
                    mc.resourceManager.open(LOCK_IDENTIFIER).use { ImageIO.read(it) }
                }.getOrNull()
                val loaded = fromResourceManager
                    ?: UILockOverlay::class.java.getResourceAsStream(LOCK_RESOURCE_PATH)?.use { ImageIO.read(it) }
                    ?: BufferedImage(10, 14, BufferedImage.TYPE_INT_ARGB)
                cachedLockImage = loaded
                loaded
            }
        }
    }

    private val messageText: UIWrappedText
    private var currentMessage: String? = null

    init {
        constrain {
            x = 0.pixels()
            y = 0.pixels()
            width = 100.percent()
            height = 100.percent()
            color = overlayColor.toConstraint()
        }

        // Consume all pointer input so controls underneath remain locked.
        onMouseClick { it.stopPropagation() }
        onMouseRelease { }
        onMouseScroll { it.stopPropagation() }

        val content = UIContainer().constrain {
            x = CenterConstraint()
            y = CenterConstraint()
            width = 84.percent()
            height = BoundingBoxConstraint()
        } childOf this

        UIImage(loadLockImage()).apply {
            textureMinFilter = UIImage.TextureScalingMode.NEAREST
            textureMagFilter = UIImage.TextureScalingMode.NEAREST
        }.constrain {
            x = CenterConstraint()
            y = 0.pixels()
            width = (LOCK_NATIVE_WIDTH * iconScale).pixels()
            height = (LOCK_NATIVE_HEIGHT * iconScale).pixels()
            color = UIScheme.cosmeticsLockIconTint.toConstraint()
        } childOf content

        messageText = UIWrappedText(" ", shadow = true, centered = true).constrain {
            x = CenterConstraint()
            y = SiblingConstraint(8f)
            width = 100.percent()
            textScale = 0.9f.pixels()
            color = UIScheme.primaryTextColor.toConstraint()
        } childOf content
        messageText.setHidden(true)
    }

    fun setMessage(message: String?) {
        val cleaned = message?.replace("\\n", "\n")?.trim()?.takeIf { it.isNotEmpty() }
        if (cleaned == currentMessage) return
        currentMessage = cleaned
        if (cleaned == null) {
            messageText.setHidden(true)
        } else {
            messageText.setText(cleaned)
            messageText.setHidden(false)
        }
    }
}