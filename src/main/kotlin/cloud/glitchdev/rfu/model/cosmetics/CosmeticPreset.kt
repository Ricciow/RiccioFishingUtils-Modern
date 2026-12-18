package cloud.glitchdev.rfu.model.cosmetics

data class CosmeticPreset(
    val id: String = "",
    val displayName: String = "",
    val unlocked: Boolean = false,
    val unlockMessage: String? = null,
    val badgeEmojiIds: List<String> = emptyList(),
    val style: NameStyle = NameStyle()
) {
    val effectiveBadgeEmojiIds: List<String>
        get() = badgeEmojiIds
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .distinct()
            .ifEmpty { listOfNotNull((style.suffixEmojiId ?: style.prefixEmojiId)?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }) }

    val primaryBadgeEmojiId: String?
        get() = effectiveBadgeEmojiIds.firstOrNull()

    fun resolveBadge(selectedEmojiId: String?, enabledFlag: Boolean): String? {
        val allowed = effectiveBadgeEmojiIds
        if (allowed.isEmpty()) return null
        val normalized = selectedEmojiId?.trim()?.lowercase()?.takeIf { it.isNotEmpty() }
        return when {
            normalized != null && normalized in allowed -> normalized
            enabledFlag -> allowed.firstOrNull()
            else -> null
        }
    }
}