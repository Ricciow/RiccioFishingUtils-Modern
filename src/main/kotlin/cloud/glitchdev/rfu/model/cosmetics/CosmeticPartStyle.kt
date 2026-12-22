package cloud.glitchdev.rfu.model.cosmetics

data class CosmeticPartStyle(
    val effect: CosmeticEffect = CosmeticEffect.SOLID,
    val colors: List<Int> = emptyList(),
    val speedPercent: Int? = null,
    val spreadPercent: Int? = null
) {
    val isAnimated: Boolean
        get() = effect.isAnimated

    val effectiveSpeedPercent: Int
        get() = (speedPercent ?: NameStyle.DEFAULT_SPEED_PERCENT)
            .coerceIn(NameStyle.MIN_SPEED_PERCENT, NameStyle.MAX_SPEED_PERCENT)

    val effectiveSpreadPercent: Int
        get() = (spreadPercent ?: NameStyle.DEFAULT_SPREAD_PERCENT)
            .coerceIn(NameStyle.MIN_SPREAD_PERCENT, NameStyle.MAX_SPREAD_PERCENT)

    fun colorAt(charIndex: Int, totalChars: Int, timeMs: Long, minLuminance: Float = 0f): Int =
        NameStyle.computeColorAt(
            effect = effect,
            palette = colors.ifEmpty { NameStyle.DEFAULT_COLORS },
            speedPercent = effectiveSpeedPercent,
            spreadPercent = effectiveSpreadPercent,
            charIndex = charIndex,
            totalChars = totalChars,
            timeMs = timeMs,
            minLuminance = minLuminance
        )
}