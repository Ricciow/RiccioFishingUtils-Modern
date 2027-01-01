package cloud.glitchdev.rfu.feature.mob

import cloud.glitchdev.rfu.config.categories.SeaCreatureConfig
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.entity.registerMobDeathEvent
import cloud.glitchdev.rfu.events.managers.entity.registerMobDetectEvent
import cloud.glitchdev.rfu.events.managers.entity.registerMobDisposeEvent
import cloud.glitchdev.rfu.events.managers.entity.registerMobUpdateEvent
import cloud.glitchdev.rfu.events.managers.lifecycle.registerTickEvent
import cloud.glitchdev.rfu.feature.Feature
import cloud.glitchdev.rfu.feature.RFUFeature
import cloud.glitchdev.rfu.gui.hud.elements.bossbar.BossHealthBarDisplay

@RFUFeature
object BossHealthBar : Feature {
    private var updateDirty = false

    override fun onInitialize(scope: EventScope) {
        updateDirty = false

        scope.registerMobDetectEvent { entities ->
            if (!SeaCreatureConfig.bossHealthBars) {
                updateDirty = false
                BossHealthBarDisplay.updateEntities(emptySet())
                return@registerMobDetectEvent
            }
            val filteredEntities = entities.filterTo(HashSet()) { !it.isRemoved() && it.hasBossBar }
            BossHealthBarDisplay.updateEntities(filteredEntities)
        }

        scope.registerMobDeathEvent { entities ->
            if (BossHealthBarDisplay.entities.removeAll(entities)) {
                updateDirty = false
                BossHealthBarDisplay.updateState()
            }
        }

        scope.registerMobDisposeEvent { entities ->
            if (BossHealthBarDisplay.entities.removeAll(entities)) {
                updateDirty = false
                BossHealthBarDisplay.updateState()
            }
        }

        scope.registerMobUpdateEvent { entity ->
            if (BossHealthBarDisplay.entities.contains(entity)) {
                updateDirty = true
            }
        }

        scope.registerTickEvent(interval = 2) {
            if (updateDirty) {
                updateDirty = false
                BossHealthBarDisplay.updateState()
            }
        }
    }
}