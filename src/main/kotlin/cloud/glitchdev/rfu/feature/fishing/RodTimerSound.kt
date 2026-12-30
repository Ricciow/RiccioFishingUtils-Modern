package cloud.glitchdev.rfu.feature.fishing

import cloud.glitchdev.rfu.config.categories.GeneralFishing
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.lifecycle.registerTickEvent
import cloud.glitchdev.rfu.feature.Feature
import cloud.glitchdev.rfu.feature.RFUFeature
import cloud.glitchdev.rfu.utils.Sounds
import cloud.glitchdev.rfu.utils.dsl.toUnformattedString

@RFUFeature
object RodTimerSound : Feature {
    private var lastRodTime = -1f

    override fun onInitialize(scope: EventScope) {
        scope.registerTickEvent(0, 2) { _ ->
            val text = RodTimer.timer?.takeUnless { it.isRemoved }?.name?.toUnformattedString()

            val currentRodTime = if (text == "!!!") {
                0f
            } else {
                text?.toFloatOrNull() ?: -1f
            }

            if (currentRodTime >= 0f && currentRodTime != lastRodTime) {
                if (currentRodTime == 0f && GeneralFishing.muteNonRfuSounds) {
                    Sounds.playSound("rfu:rod_timer_expired")
                } else if (GeneralFishing.rodTimerSound) {
                    val progress = 1f - (currentRodTime / 3.0f).coerceIn(0f, 1f)
                    val pitch = 0.5f + progress * 1.5f
                    Sounds.playSound("rfu:rod_timer", pitch)
                }
            }

            lastRodTime = currentRodTime
        }
    }
}
