package cloud.glitchdev.rfu.feature.fishing

import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.config.categories.GeneralFishing
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.connection.registerLocationEvent
import cloud.glitchdev.rfu.events.managers.entity.registerEntityAddedEvent
import cloud.glitchdev.rfu.events.managers.entity.registerEntityDataEvent
import cloud.glitchdev.rfu.events.managers.lifecycle.registerTickEvent
import cloud.glitchdev.rfu.events.managers.render.registerEntityRenderEvent
import cloud.glitchdev.rfu.feature.Feature
import cloud.glitchdev.rfu.feature.RFUFeature
import cloud.glitchdev.rfu.gui.hud.elements.RodTimerDisplay
import cloud.glitchdev.rfu.utils.dsl.toUnformattedString
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.item.Items

@RFUFeature
object RodTimer : Feature {
    var timer: ArmorStand? = null
    var currentRodTime: Float = -1f
        private set
    private var isHoldingRod = false

    override fun onInitialize(scope: EventScope) {
        scope.registerTickEvent(0, 2) { _ ->
            var currentTimer = timer
            if (currentTimer != null && currentTimer.isRemoved) {
                timer = null
                currentTimer = null
            }

            isHoldingRod = mc.player?.mainHandItem?.`is`(Items.FISHING_ROD) == true

            val newRodTime = currentTimer?.let { parseTimerText(it.name.toUnformattedString()) } ?: -1f
            currentRodTime = newRodTime

            val newMaxTime = if (newRodTime < 0f) {
                RodTimerDisplay.DEFAULT_MAX_TIME
            } else {
                maxOf(RodTimerDisplay.maxTime, newRodTime)
            }

            if (newRodTime != RodTimerDisplay.rodTime || newMaxTime != RodTimerDisplay.maxTime) {
                RodTimerDisplay.rodTime = newRodTime
                RodTimerDisplay.maxTime = newMaxTime
                RodTimerDisplay.updateState()
            }
        }

        scope.registerEntityAddedEvent(callback = ::detectTimerEntity)
        scope.registerEntityDataEvent(callback = ::detectTimerEntity)

        scope.registerEntityRenderEvent { entity, _ ->
            val currentTimer = timer ?: return@registerEntityRenderEvent true
            !(entity.id == currentTimer.id && isHoldingRod && GeneralFishing.rodTimerDisplay)
        }

        scope.registerLocationEvent {
            timer = null
            currentRodTime = -1f
        }
    }

    private fun detectTimerEntity(entity: Entity) {
        if (entity !is ArmorStand || entity.isRemoved || !entity.hasCustomName()) return
        if (timer?.isRemoved == false) return
        if (!GeneralFishing.rodTimerDisplay && !GeneralFishing.rodTimerSound && !GeneralFishing.muteNonRfuSounds) {
            return
        }
        val holdingRod = isHoldingRod || mc.player?.mainHandItem?.`is`(Items.FISHING_ROD) == true
        if (!holdingRod) return
        if (parseTimerText(entity.name.toUnformattedString()) < 0f) return

        isHoldingRod = true
        timer = entity
    }

    private fun parseTimerText(text: String): Float {
        if (text.length != 3) return -1f
        if (text == "!!!") return 0f
        if (text[1] == '.' && text[0] in '0'..'9' && text[2] in '0'..'9') {
            return ((text[0] - '0') * 10 + (text[2] - '0')) / 10f
        }
        return -1f
    }
}
