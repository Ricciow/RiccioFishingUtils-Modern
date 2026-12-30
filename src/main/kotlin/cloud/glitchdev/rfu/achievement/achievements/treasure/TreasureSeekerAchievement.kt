package cloud.glitchdev.rfu.achievement.achievements.treasure

import cloud.glitchdev.rfu.achievement.Achievement
import cloud.glitchdev.rfu.achievement.AchievementCategory
import cloud.glitchdev.rfu.achievement.AchievementDifficulty
import cloud.glitchdev.rfu.achievement.AchievementType
import cloud.glitchdev.rfu.achievement.ChecklistItem
import cloud.glitchdev.rfu.achievement.achievements.special.dyes.TenaciousTreasureTrawlerAchievement
import cloud.glitchdev.rfu.achievement.interfaces.IChecklistAchievement
import cloud.glitchdev.rfu.achievement.types.DyeAchievement
import cloud.glitchdev.rfu.achievement.types.NumericAchievement
import cloud.glitchdev.rfu.constants.chat.MessageTypes
import cloud.glitchdev.rfu.constants.fishing.TreasureDrop
import cloud.glitchdev.rfu.constants.skyblock.Dyes
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.chat.registerGameEvent
import cloud.glitchdev.rfu.events.managers.fishing.registerTreasureCatchEvent
import cloud.glitchdev.rfu.events.managers.inventory.registerContainerOpenEvent
import cloud.glitchdev.rfu.events.managers.loot.registerDyeDropEvent
import cloud.glitchdev.rfu.events.managers.progress.registerAchievementUnlockedEvent

@Achievement
object TreasureSeekerAchievement : NumericAchievement(), IChecklistAchievement {
    override val id: String = "treasure_seeker"
    override val name: String = "Treasure Seeker"
    override val description: String = "Catch every treasure drop."
    override val type: AchievementType = AchievementType.NORMAL
    override val difficulty: AchievementDifficulty = AchievementDifficulty.IMPOSSIBLE
    override val category: AchievementCategory = AchievementCategory.TREASURE_FISHING
    override val targetCount: Long = TreasureDrop.entries.size.toLong()

    private val collectedDrops = mutableSetOf<TreasureDrop>()

    override fun getChecklistItems(): List<ChecklistItem> =
        TreasureDrop.entries.map { drop ->
            ChecklistItem(
                drop.displayName,
                isCompleted || drop in collectedDrops,
                drop.category.displayName,
                drop.category.color
            )
        }

    override fun setupListeners(scope: EventScope) {
        scope.registerTreasureCatchEvent { item, _, tier ->
            val drop = TreasureDrop.fromItem(item) ?: return@registerTreasureCatchEvent
            if (tier != null ||
                drop == TreasureDrop.SWAMP_THE_FISH ||
                drop == TreasureDrop.FISH_THE_FISH ||
                drop.category == TreasureDrop.Category.MUSIC_DISCS
            ) {
                recordDrop(drop)
            }
        }

        scope.registerGameEvent(MessageTypes.TREASURES.regex) { _, _, _, match ->
            val rawName = match?.groupValues?.getOrNull(2) ?: return@registerGameEvent
            TreasureDrop.fromName(rawName)?.let(::recordDrop)
        }

        scope.registerDyeDropEvent { dyeDrop, _, _ ->
            if (dyeDrop == Dyes.TREASURE) {
                recordDrop(TreasureDrop.TREASURE_DYE)
            }
        }

        scope.registerContainerOpenEvent { containerName, _, items ->
            if (DyeAchievement.hasDroppedInDyeGuide(containerName, items, Dyes.TREASURE)) {
                recordDrop(TreasureDrop.TREASURE_DYE)
            }
        }

        scope.registerAchievementUnlockedEvent { achievement ->
            if (achievement.id == TenaciousTreasureTrawlerAchievement.id && !achievement.isCheated) {
                recordDrop(TreasureDrop.TREASURE_DYE)
            }
        }

        checkRetroactiveTreasureDye()
    }

    private fun checkRetroactiveTreasureDye() {
        if (TenaciousTreasureTrawlerAchievement.isCompleted && !TenaciousTreasureTrawlerAchievement.isCheated) {
            recordDrop(TreasureDrop.TREASURE_DYE)
        }
    }

    private fun recordDrop(drop: TreasureDrop) {
        if (collectedDrops.add(drop)) {
            currentCount = collectedDrops.size.toLong()
        }
    }

    override fun loadState(progressData: Map<String, Any>) {
        collectedDrops.clear()
        val dropsByName = TreasureDrop.entries.associateBy { it.name }
        (progressData["drops"] as? List<*>)
            ?.filterIsInstance<String>()
            ?.mapNotNull { dropsByName[it] }
            ?.let { collectedDrops.addAll(it) }
        currentCount = collectedDrops.size.toLong()
    }

    override fun saveState(): Map<String, Any> {
        val state = super.saveState().toMutableMap()
        state["drops"] = collectedDrops.map { it.name }
        return state
    }
}
