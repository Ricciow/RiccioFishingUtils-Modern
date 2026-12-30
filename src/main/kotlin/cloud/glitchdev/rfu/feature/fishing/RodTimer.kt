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
import cloud.glitchdev.rfu.utils.dsl.toExactRegex
import cloud.glitchdev.rfu.utils.dsl.toUnformattedString
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.decoration.ArmorStand

@RFUFeature
object RodTimer : Feature {
    val timerRegex = """!!!|\d\.\d""".toExactRegex()
    var timer : ArmorStand? = null
    private var isHoldingRod = false

    override fun onInitialize(scope: EventScope) {
        scope.registerTickEvent(0, 2) { _ ->
            if(timer?.isRemoved ?: true) {
                timer = null
            }

            val newRodTime = if(timer?.name?.string == "!!!") {
                0f
            } else {
                timer?.name?.string?.toFloatOrNull() ?: -1f
            }

            val newMaxTime = if (newRodTime < 0) {
                RodTimerDisplay.DEFAULT_MAX_TIME
            } else {
                maxOf(RodTimerDisplay.maxTime, newRodTime)
            }

            isHoldingRod = mc.player?.mainHandItem?.item?.descriptionId == "item.minecraft.fishing_rod"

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
        }
    }

    private fun detectTimerEntity(entity: Entity) {
        if (entity !is ArmorStand || entity.isRemoved || !entity.hasCustomName()) return
        if (!GeneralFishing.rodTimerDisplay && !GeneralFishing.rodTimerSound && !GeneralFishing.muteNonRfuSounds) {
            return
        }
        val holdingRod = isHoldingRod || mc.player?.mainHandItem?.item?.descriptionId == "item.minecraft.fishing_rod"
        if (!holdingRod) return
        if (timer != null && timer?.isRemoved != true) return
        if (!entity.name.toUnformattedString().matches(timerRegex)) return

        isHoldingRod = true
        timer = entity
    }
}
