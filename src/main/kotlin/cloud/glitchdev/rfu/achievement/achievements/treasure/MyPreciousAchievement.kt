package cloud.glitchdev.rfu.achievement.achievements.treasure

import cloud.glitchdev.rfu.achievement.Achievement
import cloud.glitchdev.rfu.achievement.AchievementCategory
import cloud.glitchdev.rfu.achievement.AchievementDifficulty
import cloud.glitchdev.rfu.achievement.AchievementType
import cloud.glitchdev.rfu.achievement.types.NumericAchievement
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.inventory.ArmorChangeEventManager
import cloud.glitchdev.rfu.events.managers.inventory.registerArmorChangeEvent
import cloud.glitchdev.rfu.utils.dsl.bobbinTimeLevel
import cloud.glitchdev.rfu.utils.dsl.skyblockId
import cloud.glitchdev.rfu.utils.dsl.toUnformattedString
import net.minecraft.world.item.ItemStack

@Achievement
object MyPreciousAchievement : NumericAchievement() {
    override val id: String = "my_precious"
    override val name: String = "My Precious"
    override val description: String = "Wear a full Bobbin' Time 5 Abyssal Armor set."
    override val type: AchievementType = AchievementType.NORMAL
    override val difficulty: AchievementDifficulty = AchievementDifficulty.HARD
    override val category: AchievementCategory = AchievementCategory.TREASURE_FISHING
    override val targetCount: Long = 4L

    private val abyssalIds = setOf(
        "ABYSSAL_HELMET",
        "ABYSSAL_CHESTPLATE",
        "ABYSSAL_LEGGINGS",
        "ABYSSAL_BOOTS"
    )

    private val abyssalNames = listOf(
        "Abyssal Helmet",
        "Abyssal Chestplate",
        "Abyssal Leggings",
        "Abyssal Boots"
    )

    override fun setupListeners(scope: EventScope) {
        scope.registerArmorChangeEvent {
            checkArmor()
        }
        checkArmor()
    }

    private fun checkArmor() {
        val count = ArmorChangeEventManager.currentArmorSet.items.count {
            isAbyssalPiece(it) && it.bobbinTimeLevel() >= 5
        }.toLong()
        if (count != currentCount) {
            currentCount = count
        }
    }

    private fun isAbyssalPiece(item: ItemStack): Boolean {
        if (item.isEmpty) return false
        val id = item.skyblockId()
        if (id != null) return id in abyssalIds
        val name = (item.customName ?: item.hoverName).toUnformattedString()
        return abyssalNames.any { name.contains(it, ignoreCase = true) }
    }
}
