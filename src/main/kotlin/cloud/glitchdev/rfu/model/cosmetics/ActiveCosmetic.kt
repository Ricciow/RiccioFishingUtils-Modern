package cloud.glitchdev.rfu.model.cosmetics

data class ActiveCosmetic(
    val uuid: String = "",
    val username: String = "",
    val presetId: String? = null,
    val flags: Int? = null,
    val prefixEmojiId: String? = null,
    val suffixEmojiId: String? = null,
    val style: NameStyle? = null
)