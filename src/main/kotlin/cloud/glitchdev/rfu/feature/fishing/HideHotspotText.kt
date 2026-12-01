package cloud.glitchdev.rfu.feature.fishing

import cloud.glitchdev.rfu.config.categories.HotSpotSettings
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.fishing.HotSpotEvents
import cloud.glitchdev.rfu.events.managers.render.registerEntityRenderEvent
import cloud.glitchdev.rfu.feature.Feature
import cloud.glitchdev.rfu.feature.RFUFeature

@RFUFeature
object HideHotspotText : Feature {
    override fun onInitialize(scope: EventScope) {
        scope.registerEntityRenderEvent { entity, _, event ->
            if (!HotSpotSettings.hideHotspotText) return@registerEntityRenderEvent
            if (HotSpotEvents.isHotspotTextEntity(entity)) {
                event.cancel()
            }
        }
    }
}
