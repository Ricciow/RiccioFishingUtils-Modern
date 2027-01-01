package cloud.glitchdev.rfu.model.cosmetics

enum class CosmeticColorTarget(
    val label: String,
    val key: String?,
    val enabledBit: Int,
    val boldBit: Int,
    val italicBit: Int
) {
    NAME("Name", null, 0, CosmeticPartFlags.NAME_BOLD, CosmeticPartFlags.NAME_ITALIC),
    LEVEL("Level", CosmeticPartFlags.KEY_LEVEL, CosmeticPartFlags.STYLE_LEVEL, CosmeticPartFlags.LEVEL_BOLD, CosmeticPartFlags.LEVEL_ITALIC),
    LEVEL_BRACKETS("Level []", CosmeticPartFlags.KEY_LEVEL_BRACKETS, CosmeticPartFlags.STYLE_LEVEL_BRACKETS, CosmeticPartFlags.LEVEL_BRACKETS_BOLD, CosmeticPartFlags.LEVEL_BRACKETS_ITALIC),
    RANK("Rank", CosmeticPartFlags.KEY_RANK, CosmeticPartFlags.STYLE_RANK, CosmeticPartFlags.RANK_BOLD, CosmeticPartFlags.RANK_ITALIC),
    RANK_PLUS("Rank +", CosmeticPartFlags.KEY_RANK_PLUS, CosmeticPartFlags.STYLE_RANK_PLUS, CosmeticPartFlags.RANK_PLUS_BOLD, CosmeticPartFlags.RANK_PLUS_ITALIC),
    EMBLEM("Emblem", CosmeticPartFlags.KEY_EMBLEM, CosmeticPartFlags.STYLE_EMBLEM, CosmeticPartFlags.EMBLEM_BOLD, CosmeticPartFlags.EMBLEM_ITALIC)
}
