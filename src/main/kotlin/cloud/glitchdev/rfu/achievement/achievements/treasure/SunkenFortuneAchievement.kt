package cloud.glitchdev.rfu.achievement.achievements.treasure

import cloud.glitchdev.rfu.achievement.Achievement
import cloud.glitchdev.rfu.achievement.AchievementCategory
import cloud.glitchdev.rfu.achievement.AchievementDifficulty
import cloud.glitchdev.rfu.achievement.AchievementType
import cloud.glitchdev.rfu.achievement.types.NumericStageAchievement
import cloud.glitchdev.rfu.constants.fishing.TreasureDrop
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.fishing.registerTreasureCatchEvent
import cloud.glitchdev.rfu.utils.dsl.compact

@Achievement
object SunkenFortuneAchievement : NumericStageAchievement() {
    override val id: String = "sunken_fortune"
    override val name: String = "Sunken Fortune"
    override val description: String = "Fish up coins from treasure catches."
    override val type: AchievementType = AchievementType.NORMAL
    override val difficulty: AchievementDifficulty = AchievementDifficulty.VERY_HARD
    override val category: AchievementCategory = AchievementCategory.TREASURE_FISHING

    override val targetStage: Int = 5
    override val resetCountOnStageAdvance: Boolean = false

    private val MILESTONES = listOf(
        10_000_000L, 25_000_000L, 50_000_000L, 100_000_000L, 250_000_000L
    )

    private val MILESTONE_NAMES = listOf(
        "Pocket Change",
        "Water Savings",
        "Deep Sea Banker",
        "Oceanic Wealth",
        "Sunken Fortune"
    )

    private val MILESTONE_DIFFICULTIES = listOf(
        AchievementDifficulty.EASY,
        AchievementDifficulty.MEDIUM,
        AchievementDifficulty.MEDIUM,
        AchievementDifficulty.HARD,
        AchievementDifficulty.VERY_HARD
    )

    init {
        MILESTONES.forEachIndexed { index, milestone ->
            addStageInfo(
                index + 1,
                MILESTONE_NAMES[index],
                "Fish up ${milestone.compact()} coins from treasure catches.",
                MILESTONE_DIFFICULTIES[index]
            )
        }
    }

    override fun setupListeners(scope: EventScope) {
        scope.registerTreasureCatchEvent { item, amount, tier ->
            if (tier == null || amount <= 0) return@registerTreasureCatchEvent
            if (TreasureDrop.fromItem(item) != TreasureDrop.COINS) return@registerTreasureCatchEvent

            addProgress(amount.toLong())
            while (!isCompleted && currentCount >= targetCount) {
                advanceStage()
            }
        }
    }

    override fun getTargetCountForStage(stage: Int): Long {
        return MILESTONES.getOrNull(stage - 1) ?: MILESTONES.last()
    }
}
