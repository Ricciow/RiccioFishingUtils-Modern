package cloud.glitchdev.rfu.gui.components.cosmetics

import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.gui.UIScheme
import gg.essential.elementa.UIComponent
import gg.essential.elementa.components.UIImage
import gg.essential.elementa.components.image.extractMcScale
import gg.essential.elementa.dsl.constrain
import gg.essential.elementa.dsl.pixels
import gg.essential.elementa.dsl.toConstraint
import gg.essential.elementa.renderer.ElementaExtractor
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import net.minecraft.resources.Identifier
import java.awt.image.BufferedImage
import java.util.concurrent.CompletableFuture
import javax.imageio.ImageIO

class UILockIcon(scale: Float) : UIComponent() {
    companion object {
        private const val LOCK_RESOURCE_PATH = "/assets/minecraft/textures/gui/sprites/container/cartography_table/locked.png"
        private val LOCK_IDENTIFIER = Identifier.withDefaultNamespace("textures/gui/sprites/container/cartography_table/locked.png")
        private const val LOCK_NATIVE_WIDTH = 10f
        private const val LOCK_NATIVE_HEIGHT = 14f

        // UIImage clears its future after reading it, so share the image that owns the texture.
        private val lockImage by lazy {
            UIImage(CompletableFuture.supplyAsync {
                val fromResourceManager = runCatching {
                    mc.resourceManager.open(LOCK_IDENTIFIER).use { ImageIO.read(it) }
                }.getOrNull()
                fromResourceManager
                    ?: UILockIcon::class.java.getResourceAsStream(LOCK_RESOURCE_PATH)?.use { ImageIO.read(it) }
                    ?: BufferedImage(10, 14, BufferedImage.TYPE_INT_ARGB)
            })
        }
    }

    init {
        constrain {
            width = (LOCK_NATIVE_WIDTH * scale).pixels()
            height = (LOCK_NATIVE_HEIGHT * scale).pixels()
            color = UIScheme.cosmeticsLockIconTint.toConstraint()
        }
    }

    override fun extractComponent(extractor: ElementaExtractor) {
        if (lockImage.isLoaded) {
            lockImage.extractMcScale(extractor, getLeft(), getTop(), getWidth(), getHeight(), getColor())
        }
    }
}

internal fun lockTooltipLines(message: String): List<Component> =
    mc.font.splitter.splitLines(Component.literal(message.replace("\\n", "\n")), 180, Style.EMPTY)
        .map { line ->
            //~ if >=26.4 'line.string' -> 'line.getString(Int.MAX_VALUE)' {
            val text = line.getString(Int.MAX_VALUE)
            //~}
            Component.literal(text).withStyle(ChatFormatting.GRAY)
        }
