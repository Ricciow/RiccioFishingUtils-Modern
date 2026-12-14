package cloud.glitchdev.rfu.feature.fishing

import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.config.categories.HotSpotSettings
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.fishing.HotSpotEvents
import cloud.glitchdev.rfu.events.managers.render.registerEntityRenderEvent
import cloud.glitchdev.rfu.feature.Feature
import cloud.glitchdev.rfu.feature.RFUFeature
import net.minecraft.world.entity.decoration.ArmorStand

@RFUFeature
object HideHotspotText : Feature {
    override fun onInitialize(scope: EventScope) {
        scope.registerEntityRenderEvent { entity, _ ->
            if (!HotSpotEvents.hasActiveLabels() || entity !is ArmorStand) return@registerEntityRenderEvent true
            if (!HotSpotSettings.hideHotspotText) return@registerEntityRenderEvent true
            val hotspot = HotSpotEvents.getHotspotForTextEntity(entity) ?: return@registerEntityRenderEvent true

            if (!HotSpotSettings.hideHotspotTextWhenInside) {
                return@registerEntityRenderEvent false
            }

            val playerPos = mc.player?.position() ?: return@registerEntityRenderEvent true
            !HotSpotEvents.isInsideHotspot(playerPos, hotspot)
        }
    }
}
