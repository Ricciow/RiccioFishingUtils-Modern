package cloud.glitchdev.rfu.achievement

import cloud.glitchdev.rfu.constants.text.TextColor

data class ChecklistItem(
    val label: String,
    val completed: Boolean,
    val category: String? = null,
    val categoryColor: TextColor = TextColor.WHITE
)
