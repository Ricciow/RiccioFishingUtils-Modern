package cloud.glitchdev.rfu.gui.components.elementa

import gg.essential.elementa.components.UIContainer
import gg.essential.elementa.renderer.ElementaExtractor
//? if >=26.4 {
import net.minecraft.client.gui.screens.social.EntityPortraitWidget
//?} else {
/*import net.minecraft.client.gui.screens.inventory.InventoryScreen
*///?}
import net.minecraft.world.entity.LivingEntity
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

class UIEntityModel(
    var entityProvider: () -> LivingEntity?,
    var scaleMultiplier: Float = 0.44f,
    var minScale: Float = 10f,
    var maxScale: Float = 48f,
    var yOffset: Float = 0.0625f,
) : UIContainer() {
    override fun extractComponent(extractor: ElementaExtractor) {
        super.extractComponent(extractor)

        val entity = entityProvider() ?: return
        val left = getLeft()
        val top = getTop()
        val right = getRight()
        val bottom = getBottom()

        val x0 = left.roundToInt()
        val y0 = top.roundToInt()
        val x1 = right.roundToInt()
        val y1 = bottom.roundToInt()
        val boxW = x1 - x0
        val boxH = y1 - y0
        if (boxW < 12 || boxH < 16) return

        val guiScale = extractor.guiScale
        val px0 = floor(left * guiScale).toInt()
        val py0 = floor(top * guiScale).toInt()
        val px1 = ceil(right * guiScale).toInt()
        val py1 = ceil(bottom * guiScale).toInt()
        if (!extractor.isVisible(px0, py0, px1, py1)) return

        val scale = (boxH * scaleMultiplier).coerceIn(minScale, maxScale)
        val currentYOffset = yOffset
        VanillaOverlayRenderer.submit { context, mouseX, mouseY ->
            //? if >=26.4 {
            EntityPortraitWidget.extractEntityInInventoryFollowsMouse(
                context, x0, y0, x1, y1, scale, currentYOffset, entity
            )
            //?} else {
            /*InventoryScreen.extractEntityInInventoryFollowsMouse(
                context, x0, y0, x1, y1, scale.roundToInt(), currentYOffset, mouseX.toFloat(), mouseY.toFloat(), entity
            )
            *///?}
        }
    }
}