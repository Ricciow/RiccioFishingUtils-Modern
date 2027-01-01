package cloud.glitchdev.rfu.achievement.achievements.isle

import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.achievement.Achievement
import cloud.glitchdev.rfu.achievement.AchievementCategory
import cloud.glitchdev.rfu.achievement.AchievementDifficulty
import cloud.glitchdev.rfu.achievement.AchievementType
import cloud.glitchdev.rfu.achievement.types.NumericAchievement
import cloud.glitchdev.rfu.constants.fishing.RareDrops
import cloud.glitchdev.rfu.constants.fishing.SeaCreatures
import cloud.glitchdev.rfu.data.mob.SkyblockEntity
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.connection.registerDisconnectEvent
import cloud.glitchdev.rfu.events.managers.connection.registerLocationEvent
import cloud.glitchdev.rfu.events.managers.loot.registerRareDropEvent
import cloud.glitchdev.rfu.events.managers.entity.registerMobDetectEvent
import cloud.glitchdev.rfu.events.managers.entity.registerMobDisposeEvent
import cloud.glitchdev.rfu.events.managers.lifecycle.registerTickEvent
import kotlin.math.abs

@Achievement
object NuclearResonanceAchievement : NumericAchievement() {
    override val id: String = "nuclear_resonance"
    override val name: String = "Nuclear Resonance"
    override val description: String = "Drop 2 Radioactive Vials back-to-back (Counts if you're close to a jawbus)"
    override val type: AchievementType = AchievementType.NORMAL
    override val difficulty: AchievementDifficulty = AchievementDifficulty.IMPOSSIBLE
    override val category: AchievementCategory = AchievementCategory.ISLE
    override val targetCount: Long = 2L

    private val SEA_CREATURE by lazy { SeaCreatures.get("Lord Jawbus") }
    private val DROP = RareDrops.RADIOACTIVE_VIAL
    private val foundJawbusses: MutableSet<SkyblockEntity> = mutableSetOf()

    private val unmatchedDisposals = mutableListOf<Long>()
    private val unmatchedDrops = mutableListOf<Long>()

    override fun setupListeners(scope: EventScope) {
        scope.onClose {
            foundJawbusses.clear()
            unmatchedDisposals.clear()
            unmatchedDrops.clear()
        }

        scope.registerLocationEvent {
            foundJawbusses.clear()
        }

        scope.registerDisconnectEvent {
            foundJawbusses.clear()
            unmatchedDisposals.clear()
            unmatchedDrops.clear()
        }

        scope.registerMobDetectEvent { entities ->
            entities.forEach { entity ->
                if (entity.sbName == SEA_CREATURE?.scName) {
                    foundJawbusses.add(entity)
                }
            }
        }

        scope.registerMobDisposeEvent { entities ->
            entities.forEach { entity ->
                if (foundJawbusses.remove(entity) &&
                    (mc.player?.distanceTo(entity.modelEntity) ?: Float.MAX_VALUE) <= 45.0
                ) {
                    unmatchedDisposals.add(System.currentTimeMillis())
                }
            }
        }

        scope.registerRareDropEvent { rareDrop, _, _ ->
            if (rareDrop == DROP) {
                unmatchedDrops.add(System.currentTimeMillis())
            }
        }

        scope.registerTickEvent(interval = 20) {
            if (unmatchedDisposals.isEmpty() && unmatchedDrops.isEmpty()) return@registerTickEvent
            val now = System.currentTimeMillis()

            val disposalIterator = unmatchedDisposals.iterator()
            while (disposalIterator.hasNext()) {
                val disposalTime = disposalIterator.next()

                val matchingDropIndex = unmatchedDrops.indexOfFirst { dropTime ->
                    abs(disposalTime - dropTime) <= 4000
                }

                if (matchingDropIndex != -1) {
                    disposalIterator.remove()
                    unmatchedDrops.removeAt(matchingDropIndex)
                    addProgress(1L)
                }
            }

            if (unmatchedDisposals.any { now - it > 4000 }) {
                unmatchedDisposals.clear()
                unmatchedDrops.clear()
                currentCount = 0L
            }

            unmatchedDrops.removeAll { now - it > 4000 }
        }
    }
}