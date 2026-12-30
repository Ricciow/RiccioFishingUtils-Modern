package cloud.glitchdev.rfu.achievement.achievements.treasure

import cloud.glitchdev.rfu.achievement.Achievement
import cloud.glitchdev.rfu.achievement.AchievementCategory
import cloud.glitchdev.rfu.achievement.AchievementDifficulty
import cloud.glitchdev.rfu.achievement.AchievementType
import cloud.glitchdev.rfu.achievement.types.NumericAchievement
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.fishing.registerSeaCreatureCatchEvent
import cloud.glitchdev.rfu.events.managers.fishing.registerTreasureCatchEvent
import cloud.glitchdev.rfu.events.managers.fishing.registerTrophyCatchEvent
import cloud.glitchdev.rfu.utils.dsl.toUnformattedString
import net.minecraft.world.item.ItemStack

@Achievement
object FlexingAchievement : NumericAchievement() {
    override val id: String = "flexing"
    override val name: String = "Flexing"
    override val description: String = "Catch 3 Flexbones in a row."
    override val type: AchievementType = AchievementType.NORMAL
    override val difficulty: AchievementDifficulty = AchievementDifficulty.HARD
    override val category: AchievementCategory = AchievementCategory.TREASURE_FISHING
    override val targetCount: Long = 3L

    override fun setupListeners(scope: EventScope) {
        scope.registerTreasureCatchEvent { item, _, _ ->
            if (isFlexbone(item)) {
                addProgress()
            } else if (currentCount > 0L) {
                currentCount = 0L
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

    private fun isFlexbone(item: ItemStack): Boolean {
        return item.hoverName.toUnformattedString().trim().equals("Flexbone", true)
    }
}
