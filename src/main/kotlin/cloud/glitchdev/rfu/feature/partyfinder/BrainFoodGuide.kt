package cloud.glitchdev.rfu.feature.partyfinder

import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.connection.registerDisconnectEvent
import cloud.glitchdev.rfu.events.managers.lifecycle.registerTickEvent
import cloud.glitchdev.rfu.events.managers.render.registerSlotRenderEvent
import cloud.glitchdev.rfu.feature.Feature
import cloud.glitchdev.rfu.feature.RFUFeature
import cloud.glitchdev.rfu.utils.Chat
import cloud.glitchdev.rfu.utils.World
import cloud.glitchdev.rfu.utils.dsl.toUnformattedString
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import net.minecraft.world.entity.player.Inventory
import net.minecraft.world.inventory.Slot
import java.awt.Color
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@RFUFeature
object BrainFoodGuide : Feature {
    private val guideTargets = mapOf(
        "SkyBlock Leveling" to listOf("Ways to Level Up"),
        "Ways to Level Up" to listOf("Consumables Tasks"),
        "Tasks ➜ Consumables" to listOf("Brain Food", "Next Page", "Previous Page")
    )

    private val highlightFillColor = Color(0, 255, 0, 128)
    private val highlightBorderColor = Color.GREEN

    private var active = false
    private var hasSeenGuideScreen = false
    private var startedAt = Instant.DISTANT_PAST
    private var closedAt: Instant? = null

    fun start() {
        active = true
        hasSeenGuideScreen = false
        startedAt = Clock.System.now()
        closedAt = null
        Chat.sendCommand("levels")
    }

    fun stop() {
        active = false
        hasSeenGuideScreen = false
        closedAt = null
    }

    override fun onInitialize(scope: EventScope) {
        scope.onClose { stop() }
        scope.registerDisconnectEvent { stop() }
        scope.registerTickEvent(interval = 5L) { updateLifecycle() }
        scope.registerSlotRenderEvent(callback = ::render)
    }

    private fun updateLifecycle() {
        if (!active) return
        if (!World.isInSkyblock) {
            stop()
            return
        }

        val now = Clock.System.now()
        if (now - startedAt >= 2.minutes) {
            stop()
            return
        }

        val screen = mc.gui.screen()
        if (screen is AbstractContainerScreen<*> && screen.title.toUnformattedString() in guideTargets) {
            hasSeenGuideScreen = true
            closedAt = null
            return
        }

        if (!hasSeenGuideScreen) {
            if (now - startedAt >= 15.seconds) {
                stop()
            }
            return
        }

        when (screen) {
            null -> {
                val closed = closedAt
                if (closed == null) {
                    closedAt = now
                } else if (now - closed >= 1.seconds) {
                    stop()
                }
            }
            is AbstractContainerScreen<*> -> closedAt = null
            else -> stop()
        }
    }

    private fun render(graphics: GuiGraphicsExtractor, screen: AbstractContainerScreen<*>, slot: Slot) {
        if (!active || !World.isInSkyblock) return
        if (slot.container is Inventory || slot.item.isEmpty) return

        val targets = guideTargets[screen.title.toUnformattedString()] ?: return
        hasSeenGuideScreen = true
        closedAt = null

        val targetIndex = targets.indexOf(slot.item.hoverName.toUnformattedString())
        if (targetIndex == -1) return

        if (targetIndex > 0) {
            val higherPriorityTargets = targets.subList(0, targetIndex)
            val hasHigherPriority = screen.menu.slots.any { menuSlot ->
                menuSlot.container !is Inventory && !menuSlot.item.isEmpty && menuSlot.item.hoverName.toUnformattedString() in higherPriorityTargets
            }
            if (hasHigherPriority) return
        }

        graphics.fill(slot.x, slot.y, slot.x + 16, slot.y + 16, highlightFillColor.rgb)
        graphics.fill(slot.x, slot.y, slot.x + 16, slot.y + 1, highlightBorderColor.rgb)
        graphics.fill(slot.x, slot.y + 15, slot.x + 16, slot.y + 16, highlightBorderColor.rgb)
        graphics.fill(slot.x, slot.y + 1, slot.x + 1, slot.y + 15, highlightBorderColor.rgb)
        graphics.fill(slot.x + 15, slot.y + 1, slot.x + 16, slot.y + 15, highlightBorderColor.rgb)
    }
}
