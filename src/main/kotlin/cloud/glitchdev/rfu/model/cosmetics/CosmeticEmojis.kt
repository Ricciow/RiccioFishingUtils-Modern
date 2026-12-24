package cloud.glitchdev.rfu.model.cosmetics

import cloud.glitchdev.rfu.constants.text.Emoji
import cloud.glitchdev.rfu.constants.text.EmojiData
import net.minecraft.resources.Identifier

object CosmeticEmojis {
    val catalog: List<EmojiData> by lazy {
        Emoji.EMOJIS.sortedBy { it.displayName.lowercase() }
    }

    private val byId: Map<String, EmojiData> by lazy {
        buildMap {
            for (emoji in Emoji.allEmojis) {
                put(emoji.id.lowercase(), emoji)
            }
            for (emoji in Emoji.EMOJIS) {
                for (alias in emoji.aliases) {
                    putIfAbsent(alias.lowercase(), emoji)
                }
            }
        }
    }

    fun findById(id: String?): EmojiData? {
        if (id.isNullOrBlank()) return null
        val key = id.trim().lowercase()
        byId[key]?.let { return it }
        val spriteId = Identifier.tryBuild("rfu", "emoji/$key") ?: return null
        return Emoji.getSprite(spriteId)
    }
}
