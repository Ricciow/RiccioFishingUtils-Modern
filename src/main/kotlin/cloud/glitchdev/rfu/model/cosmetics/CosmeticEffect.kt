package cloud.glitchdev.rfu.model.cosmetics

enum class CosmeticEffect(
    val displayName: String,
    val usesColors: Boolean,
    val usesMultipleColors: Boolean,
    val isAnimated: Boolean
) {
    SOLID("Solid", true, false, false),
    GRADIENT("Gradient", true, true, false),
    WAVE("Wave", true, true, true),
    PULSE("Pulse", true, true, true),
    RAINBOW("Rainbow", false, false, true)
}