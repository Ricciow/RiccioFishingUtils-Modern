package cloud.glitchdev.rfu.feature.other

import cloud.glitchdev.rfu.config.categories.OtherSettings
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.chat.registerAllowGameEvent
import cloud.glitchdev.rfu.feature.Feature
import cloud.glitchdev.rfu.feature.RFUFeature

@RFUFeature
object HideMessages : Feature {
    override fun onInitialize(scope: EventScope) {
        scope.registerAllowGameEvent { _, text, _, _ ->
            if (!OtherSettings.hideMessages) return@registerAllowGameEvent true

            OtherSettings.hiddenMessageTypes.none { it.matches(text) }
        }
    }
}
