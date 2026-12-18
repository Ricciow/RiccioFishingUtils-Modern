package cloud.glitchdev.rfu.model.cosmetics

object CosmeticPartFlags {
    // Part enabled bits (0-5)
    const val STYLE_LEVEL = 1 shl 0
    const val STYLE_LEVEL_BRACKETS = 1 shl 1
    const val STYLE_RANK = 1 shl 2
    const val STYLE_RANK_PLUS = 1 shl 3
    const val STYLE_EMBLEM = 1 shl 4
    const val STYLE_MENTIONS = 1 shl 5

    // Part bold bits (6-11)
    const val NAME_BOLD = 1 shl 6
    const val LEVEL_BOLD = 1 shl 7
    const val LEVEL_BRACKETS_BOLD = 1 shl 8
    const val RANK_BOLD = 1 shl 9
    const val RANK_PLUS_BOLD = 1 shl 10
    const val EMBLEM_BOLD = 1 shl 11

    // Part italic bits (12-17)
    const val NAME_ITALIC = 1 shl 12
    const val LEVEL_ITALIC = 1 shl 13
    const val LEVEL_BRACKETS_ITALIC = 1 shl 14
    const val RANK_ITALIC = 1 shl 15
    const val RANK_PLUS_ITALIC = 1 shl 16
    const val EMBLEM_ITALIC = 1 shl 17

    const val ALL_VALID_MASK = (1 shl 18) - 1
    const val PRESET_ALLOWED_MASK = STYLE_LEVEL or
        STYLE_LEVEL_BRACKETS or
        STYLE_RANK or
        STYLE_RANK_PLUS or
        STYLE_EMBLEM or
        STYLE_MENTIONS

    const val KEY_LEVEL = "l"
    const val KEY_LEVEL_BRACKETS = "lb"
    const val KEY_RANK = "r"
    const val KEY_RANK_PLUS = "rp"
    const val KEY_EMBLEM = "e"

    private val KEY_TO_ENABLED_BIT = mapOf(
        KEY_LEVEL to STYLE_LEVEL,
        KEY_LEVEL_BRACKETS to STYLE_LEVEL_BRACKETS,
        KEY_RANK to STYLE_RANK,
        KEY_RANK_PLUS to STYLE_RANK_PLUS,
        KEY_EMBLEM to STYLE_EMBLEM
    )

    fun has(flags: Int, bit: Int): Boolean = (flags and bit) != 0

    fun with(flags: Int, bit: Int, enabled: Boolean): Int =
        if (enabled) flags or bit else flags and bit.inv()

    fun filterPartStyles(parts: Map<String, CosmeticPartStyle>?, flags: Int): Map<String, CosmeticPartStyle>? {
        if (parts.isNullOrEmpty()) return null
        val filtered = parts.filterKeys { key ->
            val bit = KEY_TO_ENABLED_BIT[key] ?: return@filterKeys false
            has(flags, bit)
        }
        return filtered.takeIf { it.isNotEmpty() }
    }

    fun applyPresetFlags(presetStyleFlags: Int, playerEnabledFlags: Int): Int {
        val allowedParts = presetStyleFlags and PRESET_ALLOWED_MASK
        val effectiveEnabled = playerEnabledFlags and allowedParts
        var result = effectiveEnabled or (presetStyleFlags and (NAME_BOLD or NAME_ITALIC))
        if (has(effectiveEnabled, STYLE_LEVEL)) {
            result = result or (presetStyleFlags and (LEVEL_BOLD or LEVEL_ITALIC))
        }
        if (has(effectiveEnabled, STYLE_LEVEL_BRACKETS)) {
            result = result or (presetStyleFlags and (LEVEL_BRACKETS_BOLD or LEVEL_BRACKETS_ITALIC))
        }
        if (has(effectiveEnabled, STYLE_RANK)) {
            result = result or (presetStyleFlags and (RANK_BOLD or RANK_ITALIC))
        }
        if (has(effectiveEnabled, STYLE_RANK_PLUS)) {
            result = result or (presetStyleFlags and (RANK_PLUS_BOLD or RANK_PLUS_ITALIC))
        }
        if (has(effectiveEnabled, STYLE_EMBLEM)) {
            result = result or (presetStyleFlags and (EMBLEM_BOLD or EMBLEM_ITALIC))
        }
        return result
    }
}