package cloud.glitchdev.rfu.achievement.interfaces

import cloud.glitchdev.rfu.achievement.ChecklistItem

interface IChecklistAchievement : IAchievement {
    fun getChecklistItems(): List<ChecklistItem>
}
