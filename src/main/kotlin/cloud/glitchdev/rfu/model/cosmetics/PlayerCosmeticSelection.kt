package cloud.glitchdev.rfu.model.cosmetics

data class PlayerCosmeticSelection(
    val mode: CosmeticMode = CosmeticMode.CUSTOM,
    val presetId: String? = null,
    val effect: CosmeticEffect = CosmeticEffect.SOLID,
    val colors: List<Int> = listOf(NameStyle.DEFAULT_PRIMARY_RGB),
    val flags: Int = 0,
    val parts: Map<String, CosmeticPartStyle>? = null,
    val speedPercent: Int = NameStyle.DEFAULT_SPEED_PERCENT,
    val spreadPercent: Int = NameStyle.DEFAULT_SPREAD_PERCENT,
    val prefixEmojiId: String? = null,
    val suffixEmojiId: String? = null,
    val presetPrefixBadge: Boolean = false,
    val presetSuffixBadge: Boolean = true
) {
    fun resolveEffectiveStyle(
        unlocks: CosmeticUnlocks = CosmeticUnlocks.DEFAULT_LOCKED,
        ignoreLocks: Boolean = false
    ): NameStyle? {
        val clampedSpeed = speedPercent.coerceIn(NameStyle.MIN_SPEED_PERCENT, NameStyle.MAX_SPEED_PERCENT)
        val clampedSpread = spreadPercent.coerceIn(NameStyle.MIN_SPREAD_PERCENT, NameStyle.MAX_SPREAD_PERCENT)
        val cleanColors = colors
            .take(NameStyle.MAX_COLORS)
            .map { it and NameStyle.RGB_MASK }
            .ifEmpty { NameStyle.DEFAULT_COLORS }

        return when (mode) {
            CosmeticMode.PRESET -> {
                val preset = unlocks.findPreset(presetId) ?: return null
                if (!ignoreLocks && !preset.unlocked) return null
                val allowedParts = preset.style.flags and CosmeticPartFlags.PRESET_ALLOWED_MASK
                val effectiveEnabled = flags and allowedParts
                val resolvedFlags = CosmeticPartFlags.applyPresetFlags(preset.style.flags, effectiveEnabled)
                preset.style.copy(
                    flags = resolvedFlags,
                    parts = CosmeticPartFlags.filterPartStyles(preset.style.parts, effectiveEnabled),
                    prefixEmojiId = preset.resolveBadge(prefixEmojiId, presetPrefixBadge),
                    suffixEmojiId = preset.resolveBadge(suffixEmojiId, presetSuffixBadge)
                )
            }
            CosmeticMode.CUSTOM -> {
                if (!ignoreLocks && !unlocks.canUseCustom) return null
                val normalizedColors = if (effect.usesMultipleColors && cleanColors.size < NameStyle.MIN_MULTI_COLORS) {
                    listOf(cleanColors[0], NameStyle.DEFAULT_SECONDARY_RGB)
                } else {
                    cleanColors
                }
                val cleanFlags = flags and CosmeticPartFlags.ALL_VALID_MASK
                NameStyle(
                    effect = effect,
                    colors = normalizedColors,
                    flags = cleanFlags,
                    parts = CosmeticPartFlags.filterPartStyles(parts, cleanFlags),
                    speedPercent = clampedSpeed,
                    spreadPercent = clampedSpread,
                    prefixEmojiId = prefixEmojiId?.takeIf { it.isNotBlank() },
                    suffixEmojiId = suffixEmojiId?.takeIf { it.isNotBlank() }
                )
            }
        }
    }
}