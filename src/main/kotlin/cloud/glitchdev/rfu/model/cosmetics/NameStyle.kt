package cloud.glitchdev.rfu.model.cosmetics

import java.awt.Color
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt

data class NameStyle(
    val effect: CosmeticEffect = CosmeticEffect.SOLID,
    val colors: List<Int> = DEFAULT_COLORS,
    val flags: Int = 0,
    val parts: Map<String, CosmeticPartStyle>? = null,
    val speedPercent: Int = DEFAULT_SPEED_PERCENT,
    val spreadPercent: Int = DEFAULT_SPREAD_PERCENT,
    val prefixEmojiId: String? = null,
    val suffixEmojiId: String? = null
) {
    val styleLevelTag: Boolean get() = CosmeticPartFlags.has(flags, CosmeticPartFlags.STYLE_LEVEL)
    val styleLevelBrackets: Boolean get() = CosmeticPartFlags.has(flags, CosmeticPartFlags.STYLE_LEVEL_BRACKETS)
    val styleRankTag: Boolean get() = CosmeticPartFlags.has(flags, CosmeticPartFlags.STYLE_RANK)
    val styleRankPlus: Boolean get() = CosmeticPartFlags.has(flags, CosmeticPartFlags.STYLE_RANK_PLUS)
    val styleEmblem: Boolean get() = CosmeticPartFlags.has(flags, CosmeticPartFlags.STYLE_EMBLEM)
    val styleMentions: Boolean get() = CosmeticPartFlags.has(flags, CosmeticPartFlags.STYLE_MENTIONS)

    val bold: Boolean get() = CosmeticPartFlags.has(flags, CosmeticPartFlags.NAME_BOLD)
    val italic: Boolean get() = CosmeticPartFlags.has(flags, CosmeticPartFlags.NAME_ITALIC)
    val levelBold: Boolean get() = CosmeticPartFlags.has(flags, CosmeticPartFlags.LEVEL_BOLD)
    val levelItalic: Boolean get() = CosmeticPartFlags.has(flags, CosmeticPartFlags.LEVEL_ITALIC)
    val levelBracketsBold: Boolean get() = CosmeticPartFlags.has(flags, CosmeticPartFlags.LEVEL_BRACKETS_BOLD)
    val levelBracketsItalic: Boolean get() = CosmeticPartFlags.has(flags, CosmeticPartFlags.LEVEL_BRACKETS_ITALIC)
    val rankBold: Boolean get() = CosmeticPartFlags.has(flags, CosmeticPartFlags.RANK_BOLD)
    val rankItalic: Boolean get() = CosmeticPartFlags.has(flags, CosmeticPartFlags.RANK_ITALIC)
    val rankPlusBold: Boolean get() = CosmeticPartFlags.has(flags, CosmeticPartFlags.RANK_PLUS_BOLD)
    val rankPlusItalic: Boolean get() = CosmeticPartFlags.has(flags, CosmeticPartFlags.RANK_PLUS_ITALIC)
    val emblemBold: Boolean get() = CosmeticPartFlags.has(flags, CosmeticPartFlags.EMBLEM_BOLD)
    val emblemItalic: Boolean get() = CosmeticPartFlags.has(flags, CosmeticPartFlags.EMBLEM_ITALIC)

    fun partStyle(key: String): CosmeticPartStyle? = parts?.get(key)

    val isAnimated: Boolean
        get() = effect.isAnimated || parts?.values?.any { it.isAnimated } == true

    fun colorAt(charIndex: Int, totalChars: Int, timeMs: Long, minLuminance: Float = 0f): Int =
        computeColorAt(
            effect = effect,
            palette = colors.ifEmpty { DEFAULT_COLORS },
            speedPercent = speedPercent,
            spreadPercent = spreadPercent,
            charIndex = charIndex,
            totalChars = totalChars,
            timeMs = timeMs,
            minLuminance = minLuminance
        )

    companion object {
        const val RGB_MASK = 0xFFFFFF
        const val DEFAULT_PRIMARY_RGB = 0x55FFFF
        const val DEFAULT_SECONDARY_RGB = 0xFF66CC
        val DEFAULT_COLORS = listOf(DEFAULT_PRIMARY_RGB, DEFAULT_SECONDARY_RGB)
        const val MIN_MULTI_COLORS = 2
        const val MAX_COLORS = 6
        const val BASE_PERIOD_MS = 2800L
        const val MIN_SPEED_PERCENT = 20
        const val MAX_SPEED_PERCENT = 300
        const val DEFAULT_SPEED_PERCENT = 100
        const val MIN_SPREAD_PERCENT = 50
        const val MAX_SPREAD_PERCENT = 400
        const val DEFAULT_SPREAD_PERCENT = 100
        private const val SPREAD_REFERENCE_INTERVALS = 6
        private const val MAX_BRIGHTEN_SCALE = 3f

        fun computeColorAt(
            effect: CosmeticEffect,
            palette: List<Int>,
            speedPercent: Int,
            spreadPercent: Int,
            charIndex: Int,
            totalChars: Int,
            timeMs: Long,
            minLuminance: Float = 0f
        ): Int {
            val safeTotal = totalChars.coerceAtLeast(1)
            val normalizedPos = if (safeTotal <= 1) 0f else charIndex.toFloat() / (safeTotal - 1).toFloat()
            val safeSpeed = speedPercent.coerceIn(MIN_SPEED_PERCENT, MAX_SPEED_PERCENT)
            val period = ((BASE_PERIOD_MS * 100.0) / safeSpeed.toDouble()).roundToInt().coerceAtLeast(200).toLong()
            val spreadScale = spreadPercent.coerceIn(MIN_SPREAD_PERCENT, MAX_SPREAD_PERCENT) / 100.0
            // Match the original spacing on seven characters, regardless of text length.
            val spatialPhase = charIndex / (SPREAD_REFERENCE_INTERVALS * spreadScale * 2.0)
            val safePalette = palette.ifEmpty { DEFAULT_COLORS }

            return when (effect) {
                CosmeticEffect.SOLID -> enforceMinLuminance(safePalette[0], minLuminance)
                CosmeticEffect.GRADIENT -> sampleGradient(safePalette, normalizedPos, minLuminance)
                CosmeticEffect.WAVE -> {
                    val timeFraction = (timeMs % period).toDouble() / period.toDouble()
                    val pos = (((spatialPhase - timeFraction) % 1.0) + 1.0) % 1.0
                    sampleLoopingPalette(safePalette, pos, minLuminance)
                }
                CosmeticEffect.PULSE -> {
                    val timeFraction = (timeMs % period).toDouble() / period.toDouble()
                    sampleLoopingPalette(safePalette, timeFraction, minLuminance)
                }
                CosmeticEffect.RAINBOW -> {
                    val timeShift = (timeMs % period).toFloat() / period.toFloat()
                    val spatialPos = (spatialPhase * 0.75).toFloat()
                    val hue = ((spatialPos - timeShift) % 1f + 1f) % 1f
                    enforceMinLuminance(Color.HSBtoRGB(hue, 0.85f, 1.0f), minLuminance)
                }
            }
        }

        private fun sampleGradient(palette: List<Int>, t: Float, minLuminance: Float): Int {
            if (palette.size == 1) return enforceMinLuminance(palette[0], minLuminance)
            val clamped = t.coerceIn(0f, 1f)
            val scaled = clamped * (palette.size - 1)
            val idx = floor(scaled).toInt().coerceIn(0, palette.size - 2)
            val localT = scaled - idx
            return lerpRgb(palette[idx], palette[idx + 1], localT, minLuminance)
        }

        private fun sampleLoopingPalette(palette: List<Int>, fraction: Double, minLuminance: Float): Int {
            if (palette.size == 1) return enforceMinLuminance(palette[0], minLuminance)
            val n = palette.size
            val scaled = fraction * n
            val idx = floor(scaled).toInt() % n
            val nextIdx = (idx + 1) % n
            val localT = scaled - floor(scaled)
            val easedT = (0.5 - 0.5 * cos(localT * PI)).toFloat()
            return lerpRgb(palette[idx], palette[nextIdx], easedT, minLuminance)
        }

        fun relativeLuminance(rgb: Int): Float {
            val r = ((rgb shr 16) and 0xFF) / 255f
            val g = ((rgb shr 8) and 0xFF) / 255f
            val b = (rgb and 0xFF) / 255f
            return relativeLuminance(r, g, b)
        }

        private fun relativeLuminance(r: Float, g: Float, b: Float): Float =
            0.2126f * r + 0.7152f * g + 0.0722f * b

        fun enforceMinLuminance(rgb: Int, minLuminance: Float): Int {
            if (minLuminance <= 0f) return rgb and RGB_MASK
            return packRgb(
                ((rgb shr 16) and 0xFF).toFloat(),
                ((rgb shr 8) and 0xFF).toFloat(),
                (rgb and 0xFF).toFloat(),
                minLuminance
            )
        }

        private fun packRgb(red: Float, green: Float, blue: Float, minLuminance: Float): Int {
            val target = minLuminance.coerceIn(0f, 0.9f)
            if (target <= 0f) return roundedRgb(red, green, blue)

            var r = (red / 255f).coerceIn(0f, 1f)
            var g = (green / 255f).coerceIn(0f, 1f)
            var b = (blue / 255f).coerceIn(0f, 1f)
            val lum = relativeLuminance(r, g, b)
            if (lum >= target) return roundedRgb(red, green, blue)

            // Cap multiplicative gain so near-black 8-bit quantization noise isn't amplified into vivid hues.
            val maxChannel = maxOf(r, g, b)
            if (lum > 0f && maxChannel > 0f) {
                val scale = minOf(target / lum, 1f / maxChannel, MAX_BRIGHTEN_SCALE)
                r = (r * scale).coerceIn(0f, 1f)
                g = (g * scale).coerceIn(0f, 1f)
                b = (b * scale).coerceIn(0f, 1f)
            }

            // Fill any remaining luminance gap by blending toward white (preserves hue smoothly into #000000).
            val scaledLum = relativeLuminance(r, g, b)
            if (scaledLum < target) {
                val t = ((target - scaledLum) / (1f - scaledLum)).coerceIn(0f, 1f)
                r += (1f - r) * t
                g += (1f - g) * t
                b += (1f - b) * t
            }

            return roundedRgb(r * 255f, g * 255f, b * 255f)
        }

        private fun roundedRgb(red: Float, green: Float, blue: Float): Int {
            val outR = red.roundToInt().coerceIn(0, 255)
            val outG = green.roundToInt().coerceIn(0, 255)
            val outB = blue.roundToInt().coerceIn(0, 255)
            return (outR shl 16) or (outG shl 8) or outB
        }

        @JvmOverloads
        fun lerpRgb(startRgb: Int, endRgb: Int, factor: Float, minLuminance: Float = 0f): Int {
            val t = factor.coerceIn(0f, 1f)
            // Brighten stops before interpolating so gradients stay smooth across dark/black stops.
            val resolvedStart = enforceMinLuminance(startRgb, minLuminance)
            val resolvedEnd = enforceMinLuminance(endRgb, minLuminance)

            val r1 = (resolvedStart shr 16) and 0xFF
            val g1 = (resolvedStart shr 8) and 0xFF
            val b1 = resolvedStart and 0xFF

            val r2 = (resolvedEnd shr 16) and 0xFF
            val g2 = (resolvedEnd shr 8) and 0xFF
            val b2 = resolvedEnd and 0xFF

            val r = r1 + (r2 - r1) * t
            val g = g1 + (g2 - g1) * t
            val b = b1 + (b2 - b1) * t
            return roundedRgb(r, g, b)
        }

        fun formatHex(rgb: Int): String = String.format("#%06X", rgb and RGB_MASK)

        fun formatSpeed(speedPercent: Int): String =
            String.format("%.1fx", speedPercent.coerceIn(MIN_SPEED_PERCENT, MAX_SPEED_PERCENT) / 100.0)

        fun formatSpread(spreadPercent: Int): String =
            String.format("%.1fx", spreadPercent.coerceIn(MIN_SPREAD_PERCENT, MAX_SPREAD_PERCENT) / 100.0)

        fun parseHex(raw: String): Int? {
            val cleaned = raw.trim().removePrefix("#")
            if (cleaned.length != 6) return null
            return cleaned.toIntOrNull(16)?.and(RGB_MASK)
        }

        fun hsvToRgb(hueDegrees: Float, saturation: Float, value: Float): Int {
            val h = ((hueDegrees % 360f) + 360f) % 360f
            val s = saturation.coerceIn(0f, 1f)
            val v = value.coerceIn(0f, 1f)
            return Color.HSBtoRGB(h / 360f, s, v) and RGB_MASK
        }

        fun rgbToHsv(rgb: Int): FloatArray {
            val r = (rgb shr 16) and 0xFF
            val g = (rgb shr 8) and 0xFF
            val b = rgb and 0xFF
            val hsb = Color.RGBtoHSB(r, g, b, null)
            return floatArrayOf(floor(hsb[0] * 360f * 100f) / 100f, hsb[1], hsb[2])
        }
    }
}
