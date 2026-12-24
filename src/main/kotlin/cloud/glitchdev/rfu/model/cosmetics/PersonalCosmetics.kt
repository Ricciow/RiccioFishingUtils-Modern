package cloud.glitchdev.rfu.model.cosmetics

data class PersonalCosmetics(
    val canUseCustom: Boolean = false,
    val customUnlockMessage: String? = null,
    val unlockedBadges: List<String> = emptyList(),
    val presets: List<CosmeticPreset> = emptyList(),
    val selection: PlayerCosmeticSelection? = null,
    val lockedBadges: Map<String, String>? = null
) {
    fun toUnlocks(): CosmeticUnlocks = CosmeticUnlocks(
        canUseCustom = canUseCustom,
        customUnlockMessage = customUnlockMessage,
        unlockedBadges = unlockedBadges,
        presets = presets,
        lockedBadges = lockedBadges.orEmpty()
    )
}
