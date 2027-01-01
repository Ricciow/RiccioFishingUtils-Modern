package cloud.glitchdev.rfu.gui.components.elementa

import gg.essential.elementa.components.UIContainer
import gg.essential.elementa.effects.ScissorEffect
import gg.essential.elementa.renderer.ElementaExtractor
import gg.essential.universal.UResolution
import net.minecraft.world.item.ItemStack
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt

class UIItemStack(
    var itemProvider: () -> ItemStack?,
) : UIContainer() {
    constructor(item: ItemStack) : this({ item })

    override fun extractComponent(extractor: ElementaExtractor) {
        super.extractComponent(extractor)

        val stack = itemProvider()?.takeUnless { it.isEmpty } ?: return
        val left = getLeft()
        val top = getTop()
        val right = getRight()
        val bottom = getBottom()
        val boxW = right - left
        val boxH = bottom - top
        if (boxW < 1f || boxH < 1f) return

        val guiScale = extractor.guiScale
        val px0 = floor(left * guiScale).toInt()
        val py0 = floor(top * guiScale).toInt()
        val px1 = ceil(right * guiScale).toInt()
        val py1 = ceil(bottom * guiScale).toInt()
        if (!extractor.isVisible(px0, py0, px1, py1)) return

        val scissor = ScissorEffect.currentScissorState?.let { state ->
            val scaleFactor = UResolution.scaleFactor
            if (state.width <= 0 || state.height <= 0 || scaleFactor <= 0.0) return
            val sx0 = (state.x / scaleFactor).roundToInt()
            val sy0 = ((UResolution.viewportHeight - state.y - state.height) / scaleFactor).roundToInt()
            val sx1 = ((state.x + state.width) / scaleFactor).roundToInt()
            val sy1 = ((UResolution.viewportHeight - state.y) / scaleFactor).roundToInt()
            if (sx1 <= sx0 || sy1 <= sy0) return
            ScissorRect(sx0, sy0, sx1, sy1)
        }

        val itemSize = min(boxW, boxH)
        val scale = itemSize / 16f
        val drawX = left + (boxW - itemSize) / 2f
        val drawY = top + (boxH - itemSize) / 2f

        VanillaOverlayRenderer.submit { context, _, _ ->
            if (scissor != null) {
                context.enableScissor(scissor.x0, scissor.y0, scissor.x1, scissor.y1)
            }
            val pose = context.pose()
            pose.pushMatrix()
            pose.translate(drawX, drawY)
            pose.scale(scale, scale)
            context.fakeItem(stack, 0, 0)
            pose.popMatrix()
            if (scissor != null) {
                context.disableScissor()
            }
        }
    }

    private data class ScissorRect(val x0: Int, val y0: Int, val x1: Int, val y1: Int)
}
