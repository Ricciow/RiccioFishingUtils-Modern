package cloud.glitchdev.rfu.achievement.achievements.special.dyes

import cloud.glitchdev.rfu.achievement.Achievement
import cloud.glitchdev.rfu.achievement.AchievementCategory
import cloud.glitchdev.rfu.achievement.AchievementDifficulty
import cloud.glitchdev.rfu.achievement.AchievementType
import cloud.glitchdev.rfu.achievement.BaseAchievement
import cloud.glitchdev.rfu.constants.skyblock.Dyes
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.chat.registerGameEvent
import cloud.glitchdev.rfu.events.managers.loot.DropEvents
import cloud.glitchdev.rfu.utils.dsl.isUser
import cloud.glitchdev.rfu.utils.dsl.removeRankTag

@Achievement
object JealousFisherAchievement : BaseAchievement() {
    override val id: String = "jealous_fisher"
    override val name: String = "Jealous Fisher"
    override val description: String = "Witness another player drop a Carmine, Aquamarine, Treasure, Iceberg or Midnight Dye."
    override val type: AchievementType = AchievementType.NORMAL
    override val difficulty: AchievementDifficulty = AchievementDifficulty.HARD
    override val category: AchievementCategory = AchievementCategory.SPECIAL

    private val fishingDyes = setOf(Dyes.CARMINE, Dyes.AQUAMARINE, Dyes.TREASURE, Dyes.MIDNIGHT, Dyes.ICEBERG)

    override fun setupListeners(scope: EventScope) {
        scope.registerGameEvent(filter = DropEvents.DYE_REGEX) { _, _, _, matches ->
            val (_, username, dropName) = matches?.groupValues ?: return@registerGameEvent
            if (Dyes.getRelatedDye(dropName) in fishingDyes && !username.removeRankTag().isUser()) {
                complete()
            }
        }
    }
}
