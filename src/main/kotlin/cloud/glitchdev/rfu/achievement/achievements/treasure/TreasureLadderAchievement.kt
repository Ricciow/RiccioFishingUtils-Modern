package cloud.glitchdev.rfu.achievement.achievements.treasure

import cloud.glitchdev.rfu.achievement.Achievement
import cloud.glitchdev.rfu.achievement.AchievementCategory
import cloud.glitchdev.rfu.achievement.AchievementDifficulty
import cloud.glitchdev.rfu.achievement.AchievementType
import cloud.glitchdev.rfu.achievement.types.NumericAchievement
import cloud.glitchdev.rfu.constants.fishing.TreasureTier
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.fishing.registerSeaCreatureCatchEvent
import cloud.glitchdev.rfu.events.managers.fishing.registerTreasureCatchEvent
import cloud.glitchdev.rfu.events.managers.fishing.registerTrophyCatchEvent

@Achievement
object TreasureLadderAchievement : NumericAchievement() {
    override val id: String = "treasure_ladder"
    override val name: String = "Treasure Ladder"
    override val description: String = "Catch a Good, Great, and Outstanding treasure in a row."
    override val type: AchievementType = AchievementType.NORMAL
    override val difficulty: AchievementDifficulty = AchievementDifficulty.VERY_HARD
    override val category: AchievementCategory = AchievementCategory.TREASURE_FISHING
    override val targetCount: Long = 3L

    override fun setupListeners(scope: EventScope) {
        scope.registerTreasureCatchEvent { _, _, tier ->
            val nextCount = when (tier) {
                TreasureTier.GOOD -> 1L
                TreasureTier.GREAT if currentCount == 1L -> 2L
                TreasureTier.OUTSTANDING if currentCount == 2L -> 3L
                else -> 0L
            }
            if (nextCount != currentCount) {
                currentCount = nextCount
            }
        }

        scope.registerSeaCreatureCatchEvent { _, _, _, _, _ ->
            if (currentCount > 0L) {
                currentCount = 0L
            }
        }

        scope.registerTrophyCatchEvent { _, _, _, _ ->
            if (currentCount > 0L) {
                currentCount = 0L
            }
        }
    }
}
