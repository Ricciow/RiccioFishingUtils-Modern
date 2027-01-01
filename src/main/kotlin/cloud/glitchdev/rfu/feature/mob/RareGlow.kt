package cloud.glitchdev.rfu.feature.mob

import cloud.glitchdev.rfu.config.categories.SeaCreatureConfig
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.entity.registerMobDetectEvent
import cloud.glitchdev.rfu.feature.Feature
import cloud.glitchdev.rfu.feature.RFUFeature

@RFUFeature
object RareGlow : Feature {
    override fun onInitialize(scope: EventScope) {
        scope.registerMobDetectEvent { entities ->
            val glowEnabled = SeaCreatureConfig.rareScGlow
            for (entity in entities) {
                if (glowEnabled && entity.isRare) {
                    if (!entity.isGlowing()) entity.setGlowing(true)
                } else if (entity.isGlowing()) {
                    entity.setGlowing(false)
                }
            }
        }
    }
}
