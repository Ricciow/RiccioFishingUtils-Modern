package cloud.glitchdev.rfu.feature.fishing

import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.config.categories.LavaFishing
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.render.registerSlotRenderEvent
import cloud.glitchdev.rfu.feature.Feature
import cloud.glitchdev.rfu.feature.RFUFeature
import cloud.glitchdev.rfu.utils.World
import cloud.glitchdev.rfu.utils.dsl.skyblockId
import cloud.glitchdev.rfu.utils.dsl.toUnformattedString
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.network.chat.Component
import net.minecraft.world.inventory.Slot

@RFUFeature
object HighlightItensToSell : Feature {
    private val itemIds = setOf(
        "PITCHIN_KOI",
        "STAFF_OF_THE_VOLCANO",
        "BLADE_OF_THE_VOLCANO",
        "SLUG_BOOTS",
        "MOOGMA_LEGGINGS",
        "FLAMING_CHESTPLATE",
        "TAURUS_HELMET"
    )

    private var cachedTitle: Component? = null
    private var cachedIsTrades = false

    override fun onInitialize(scope: EventScope) {
        scope.onClose {
            cachedTitle = null
            cachedIsTrades = false
        }
        scope.registerSlotRenderEvent(callback = ::render)
    }

    private fun isTradesScreen(screen: AbstractContainerScreen<*>): Boolean {
        val title = screen.title
        if (cachedTitle !== title) {
            cachedTitle = title
            cachedIsTrades = title.toUnformattedString() == "Trades"
        }
        return cachedIsTrades
    }

    private fun render(graphics: GuiGraphicsExtractor, screen: AbstractContainerScreen<*>, slot: Slot) {
        if (!LavaFishing.highlightItemsToSell || !World.isInSkyblock) return
        if (!isTradesScreen(screen)) return
        val player = mc.player ?: return
        if (slot.container !== player.inventory || slot.item.isEmpty) return

        val id = slot.item.skyblockId() ?: return
        if (id !in itemIds) return

        graphics.fill(slot.x, slot.y, slot.x + 16, slot.y + 16, 0x8000FF00.toInt())
    }
}
