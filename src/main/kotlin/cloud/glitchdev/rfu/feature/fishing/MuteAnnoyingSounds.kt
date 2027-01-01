package cloud.glitchdev.rfu.feature.fishing

import cloud.glitchdev.rfu.config.categories.GeneralFishing
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.ui.registerSoundPlayEvent
import cloud.glitchdev.rfu.feature.Feature
import cloud.glitchdev.rfu.feature.RFUFeature
import cloud.glitchdev.rfu.utils.World

@RFUFeature
object MuteAnnoyingSounds : Feature {
    override fun onInitialize(scope: EventScope) {
        scope.registerSoundPlayEvent { sound, cancelable ->
            if (!GeneralFishing.muteAnnoyingSounds) return@registerSoundPlayEvent

            val soundId = sound.identifier
            val island = World.island
            if (GeneralFishing.mutedAnnoyingSounds.any { it.matches(soundId, island) }) {
                cancelable.cancel()
            }
        }
    }
}
