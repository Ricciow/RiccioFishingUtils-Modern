package cloud.glitchdev.rfu.model.cosmetics

data class CosmeticUnlocks(
    val canUseCustom: Boolean = false,
    val customUnlockMessage: String? = null,
    val unlockedBadges: List<String> = emptyList(),
    val presets: List<CosmeticPreset> = emptyList(),
    val lockedBadges: Map<String, String> = emptyMap()
) {
    fun findPreset(id: String?): CosmeticPreset? {
        if (id.isNullOrBlank()) return null
        return presets.find { it.id.equals(id, ignoreCase = true) }
    }

    fun isPresetUnlocked(id: String?): Boolean = findPreset(id)?.unlocked == true

    companion object {
        val DEFAULT_LOCKED = CosmeticUnlocks()
    }
}
