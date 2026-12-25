package cloud.glitchdev.rfu.gui.components.cosmetics

import cloud.glitchdev.rfu.gui.UIScheme
import cloud.glitchdev.rfu.gui.components.colors
import cloud.glitchdev.rfu.gui.components.textinput.UIDecoratedTextInput
import cloud.glitchdev.rfu.model.cosmetics.NameStyle
import gg.essential.elementa.components.GradientComponent
import gg.essential.elementa.components.UIContainer
import gg.essential.elementa.components.UIRoundedRectangle
import gg.essential.elementa.components.UIText
import gg.essential.elementa.constraints.CenterConstraint
import gg.essential.elementa.constraints.FillConstraint
import gg.essential.elementa.constraints.SiblingConstraint
import gg.essential.elementa.constraints.TextAspectConstraint
import gg.essential.elementa.dsl.childOf
import gg.essential.elementa.dsl.constrain
import gg.essential.elementa.dsl.max
import gg.essential.elementa.dsl.minus
import gg.essential.elementa.dsl.percent
import gg.essential.elementa.dsl.pixels
import gg.essential.elementa.dsl.plus
import gg.essential.elementa.dsl.toConstraint
import java.awt.Color

class UIColorPicker(
    initialColors: List<Int> = listOf(NameStyle.DEFAULT_PRIMARY_RGB),
    var onColorsChange: (List<Int>) -> Unit = {}
) : UIContainer() {
    companion object {
        private const val STOP_BAR_HEIGHT = 18f
        private const val STOP_BAR_GAP = 5f
        private const val HUE_BAR_WIDTH = 16f
        private const val PICKER_GAP = 6f
        private const val SV_CURSOR_SIZE = 7f
        private const val HUE_CURSOR_HEIGHT = 4f
        private val HUE_STOPS = arrayOf(
            Color(255, 0, 0),
            Color(255, 255, 0),
            Color(0, 255, 0),
            Color(0, 255, 255),
            Color(0, 0, 255),
            Color(255, 0, 255),
            Color(255, 0, 0)
        )
    }

    private val colors = initialColors
        .ifEmpty { listOf(NameStyle.DEFAULT_PRIMARY_RGB) }
        .map { it and NameStyle.RGB_MASK }
        .toMutableList()
    private var selectedIndex = 0
    private var multiColor = false

    private var hue = 0f
    private var saturation = 1f
    private var brightness = 1f
    private var currentRgb = colors.first()
    private var isDraggingSv = false
    private var isDraggingHue = false
    private var suppressHexCallback = false

    private var enabledState = true
    var isEnabled: Boolean
        get() = enabledState
        set(value) {
            if (enabledState == value) return
            applyEnabled(value)
            updateVisuals()
            if (::stopBar.isInitialized) {
                syncStopBar(rebuild = false)
            }
        }

    private lateinit var stopBar: UIColorStopBar
    private lateinit var svFrame: UIRoundedRectangle
    private lateinit var svBox: UIContainer
    private lateinit var svHueLayer: GradientComponent
    private lateinit var svDarkLayer: GradientComponent
    private lateinit var svCursor: UIRoundedRectangle
    private lateinit var svCursorInner: UIRoundedRectangle
    private lateinit var hueFrame: UIRoundedRectangle
    private lateinit var hueBar: UIContainer
    private val hueSegments = mutableListOf<GradientComponent>()
    private lateinit var hueCursor: UIRoundedRectangle
    private lateinit var swatchBorder: UIRoundedRectangle
    private lateinit var swatchPreview: UIRoundedRectangle
    private lateinit var hexLabel: UIText
    private lateinit var hexInput: UIDecoratedTextInput

    init {
        val hsv = NameStyle.rgbToHsv(currentRgb)
        hue = hsv[0]
        saturation = hsv[1]
        brightness = hsv[2]
        create()
        syncStopBar(rebuild = true)
        updateVisuals(updateHexText = true)
    }

    fun getColors(): List<Int> = colors.toList()

    fun resetSelection() {
        selectedIndex = 0
        if (::stopBar.isInitialized) {
            stopBar.cancelDrag(refresh = false)
        }
    }

    fun cancelDrag() {
        isDraggingSv = false
        isDraggingHue = false
        if (::stopBar.isInitialized) {
            stopBar.cancelDrag()
        }
    }

    fun setState(
        colors: List<Int>,
        multiColor: Boolean,
        enabled: Boolean = isEnabled,
        updatePicker: Boolean = true,
        rebuildStops: Boolean = false
    ) {
        val enabledChanged = enabled != enabledState
        if (enabledChanged) {
            applyEnabled(enabled)
        }
        this.multiColor = multiColor

        if (!stopBar.isDragging || rebuildStops) {
            this.colors.clear()
            val cleanColors = colors
                .ifEmpty { listOf(NameStyle.DEFAULT_PRIMARY_RGB) }
                .map { it and NameStyle.RGB_MASK }
            this.colors.addAll(cleanColors)
            selectedIndex = if (!multiColor) {
                0
            } else {
                selectedIndex.coerceIn(0, this.colors.lastIndex)
            }
        }

        syncStopBar(rebuild = rebuildStops)
        if (updatePicker) {
            loadSelectedColorIntoPicker()
        } else if (enabledChanged) {
            updateVisuals(updateHexText = false)
        }
    }

    private fun applyEnabled(value: Boolean) {
        enabledState = value
        if (!value) {
            isDraggingSv = false
            isDraggingHue = false
            if (::stopBar.isInitialized) {
                stopBar.cancelDrag(refresh = false)
            }
        }
        if (::hexInput.isInitialized) {
            hexInput.isEnabled = value
        }
    }

    private fun create() {
        stopBar = UIColorStopBar(
            onSelect = { index ->
                if (!isEnabled) return@UIColorStopBar
                selectedIndex = index.coerceIn(0, colors.lastIndex)
                loadSelectedColorIntoPicker()
            },
            onReorder = { fromIndex, toIndex ->
                if (!isEnabled || !multiColor) return@UIColorStopBar
                if (fromIndex !in colors.indices || toIndex !in colors.indices) return@UIColorStopBar
                val moved = colors.removeAt(fromIndex)
                colors.add(toIndex, moved)
                selectedIndex = toIndex
                onColorsChange(colors.toList())
            },
            onAdd = {
                if (!isEnabled || !multiColor || colors.size >= NameStyle.MAX_COLORS) return@UIColorStopBar
                colors.add(0xFFFFFF)
                selectedIndex = colors.lastIndex
                loadSelectedColorIntoPicker()
                syncStopBar(rebuild = true)
                onColorsChange(colors.toList())
            },
            onRemove = {
                if (!isEnabled || !multiColor || colors.size <= NameStyle.MIN_MULTI_COLORS) return@UIColorStopBar
                val idx = selectedIndex.coerceIn(0, colors.lastIndex)
                colors.removeAt(idx)
                selectedIndex = idx.coerceAtMost(colors.lastIndex)
                loadSelectedColorIntoPicker()
                syncStopBar(rebuild = true)
                onColorsChange(colors.toList())
            }
        ).constrain {
            x = 0.pixels()
            y = 0.pixels()
            width = 100.percent()
            height = STOP_BAR_HEIGHT.pixels()
        } childOf this

        val pickerBody = UIContainer().constrain {
            x = 0.pixels()
            y = SiblingConstraint(STOP_BAR_GAP)
            width = 100.percent()
            height = max(58.pixels(), 100.percent() - (STOP_BAR_HEIGHT + STOP_BAR_GAP).pixels())
        } childOf this

        val pickerArea = UIContainer().constrain {
            x = 0.pixels()
            y = 0.pixels()
            width = 100.percent()
            height = max(36.pixels(), 100.percent() - 23.pixels())
        } childOf pickerBody

        svFrame = UIRoundedRectangle(3f).constrain {
            x = 0.pixels()
            y = 0.pixels()
            width = 100.percent() - (HUE_BAR_WIDTH + PICKER_GAP).pixels()
            height = 100.percent()
            color = UIScheme.cosmeticsPickerFrameBorder.toConstraint()
        } childOf pickerArea

        svBox = UIContainer().constrain {
            x = 1.pixels()
            y = 1.pixels()
            width = 100.percent() - 2.pixels()
            height = 100.percent() - 2.pixels()
        } childOf svFrame

        svHueLayer = GradientComponent(
            startColor = Color.WHITE,
            endColor = Color(NameStyle.hsvToRgb(hue, 1f, 1f)),
            direction = GradientComponent.GradientDirection.LEFT_TO_RIGHT
        ).constrain {
            width = 100.percent()
            height = 100.percent()
        } childOf svBox

        svDarkLayer = GradientComponent(
            startColor = Color(0, 0, 0, 0),
            endColor = Color.BLACK,
            direction = GradientComponent.GradientDirection.TOP_TO_BOTTOM
        ).constrain {
            width = 100.percent()
            height = 100.percent()
        } childOf svBox

        svCursor = UIRoundedRectangle(SV_CURSOR_SIZE / 2f).constrain {
            width = SV_CURSOR_SIZE.pixels()
            height = SV_CURSOR_SIZE.pixels()
            color = Color.WHITE.toConstraint()
        } childOf svBox

        svCursorInner = UIRoundedRectangle((SV_CURSOR_SIZE - 3f) / 2f).constrain {
            x = CenterConstraint()
            y = CenterConstraint()
            width = (SV_CURSOR_SIZE - 3f).pixels()
            height = (SV_CURSOR_SIZE - 3f).pixels()
            color = UIScheme.cosmeticsPickerCursorInner.toConstraint()
        } childOf svCursor

        svBox.onMouseClick { event ->
            if (!isEnabled) return@onMouseClick
            event.stopPropagation()
            isDraggingSv = true
            updateSvFromMouse(event.relativeX, event.relativeY)
        }.onMouseDrag { mouseX, mouseY, mouseButton ->
            if (!isEnabled || mouseButton != 0 || !isDraggingSv) return@onMouseDrag
            updateSvFromMouse(mouseX, mouseY)
        }.onMouseRelease {
            isDraggingSv = false
        }

        hueFrame = UIRoundedRectangle(3f).constrain {
            x = 0.pixels(alignOpposite = true)
            y = 0.pixels()
            width = HUE_BAR_WIDTH.pixels()
            height = 100.percent()
            color = UIScheme.cosmeticsPickerFrameBorder.toConstraint()
        } childOf pickerArea

        hueBar = UIContainer().constrain {
            x = 1.pixels()
            y = 1.pixels()
            width = 100.percent() - 2.pixels()
            height = 100.percent() - 2.pixels()
        } childOf hueFrame

        hueSegments.clear()
        val segmentHeightPercent = 100f / 6f
        for (i in 0 until 6) {
            val segment = GradientComponent(
                startColor = HUE_STOPS[i],
                endColor = HUE_STOPS[i + 1],
                direction = GradientComponent.GradientDirection.TOP_TO_BOTTOM
            ).constrain {
                x = 0.pixels()
                y = (i * segmentHeightPercent).percent()
                width = 100.percent()
                height = (segmentHeightPercent + 0.5f).percent()
            } childOf hueBar
            hueSegments.add(segment)
        }

        hueCursor = UIRoundedRectangle(1.5f).constrain {
            x = (-1).pixels()
            width = 100.percent() + 2.pixels()
            height = HUE_CURSOR_HEIGHT.pixels()
            color = Color.WHITE.toConstraint()
        } childOf hueBar

        hueBar.onMouseClick { event ->
            if (!isEnabled) return@onMouseClick
            event.stopPropagation()
            isDraggingHue = true
            updateHueFromMouse(event.relativeY)
        }.onMouseDrag { _, mouseY, mouseButton ->
            if (!isEnabled || mouseButton != 0 || !isDraggingHue) return@onMouseDrag
            updateHueFromMouse(mouseY)
        }.onMouseRelease {
            isDraggingHue = false
        }

        val hexRow = UIContainer().constrain {
            x = 0.pixels()
            y = 0.pixels(alignOpposite = true)
            width = 100.percent()
            height = 18.pixels()
        } childOf pickerBody

        swatchBorder = UIRoundedRectangle(3f).constrain {
            x = 0.pixels()
            y = CenterConstraint()
            width = 28.pixels()
            height = 18.pixels()
            color = UIScheme.cosmeticsPickerSwatchBorder.toConstraint()
        } childOf hexRow

        swatchPreview = UIRoundedRectangle(2f).constrain {
            x = CenterConstraint()
            y = CenterConstraint()
            width = 100.percent() - 2.pixels()
            height = 100.percent() - 2.pixels()
            color = Color(currentRgb).toConstraint()
        } childOf swatchBorder

        hexLabel = UIText("Hex").constrain {
            x = SiblingConstraint(6f)
            y = CenterConstraint()
            width = TextAspectConstraint()
            height = (9f * 0.9f).pixels()
            color = UIScheme.secondaryTextColor.toConstraint()
        } childOf hexRow

        hexInput = UIDecoratedTextInput("#RRGGBB", 3f, maxChars = 7) { text ->
            if (suppressHexCallback || !isEnabled) return@UIDecoratedTextInput
            val parsed = NameStyle.parseHex(text) ?: return@UIDecoratedTextInput
            if (parsed != currentRgb) {
                currentRgb = parsed
                val hsv = NameStyle.rgbToHsv(parsed)
                if (hsv[1] > 0.001f && hsv[2] > 0.001f) {
                    hue = hsv[0]
                }
                saturation = hsv[1]
                brightness = hsv[2]
                updateVisuals(updateHexText = false)
                commitSelectedColor(currentRgb)
            }
        }.colors {
            primaryColor = UIScheme.cosmeticsPickerInputBg.toConstraint()
            hoverColor = UIScheme.cosmeticsPickerInputHoverBg.toConstraint()
            textColor = UIScheme.primaryTextColor.toConstraint()
        }.constrain {
            x = SiblingConstraint(5f)
            y = CenterConstraint()
            width = FillConstraint()
            height = 18.pixels()
        } childOf hexRow

        constrain {
            height = 104.pixels()
        }
    }

    private fun loadSelectedColorIntoPicker() {
        val idx = selectedIndex.coerceIn(0, colors.lastIndex)
        val clean = colors[idx] and NameStyle.RGB_MASK
        currentRgb = clean
        val hsv = NameStyle.rgbToHsv(clean)
        if (hsv[1] > 0.001f && hsv[2] > 0.001f) {
            hue = hsv[0]
        }
        saturation = hsv[1]
        brightness = hsv[2]
        updateVisuals(updateHexText = true)
    }

    private fun syncStopBar(rebuild: Boolean) {
        stopBar.setState(
            colors = colors,
            selectedIndex = selectedIndex,
            multiColor = multiColor,
            enabled = isEnabled,
            canAdd = isEnabled && multiColor && colors.size < NameStyle.MAX_COLORS,
            canRemove = isEnabled && multiColor && colors.size > NameStyle.MIN_MULTI_COLORS,
            rebuild = rebuild
        )
    }

    private fun updateSvFromMouse(relativeX: Float, relativeY: Float) {
        val boxW = svBox.getWidth().coerceAtLeast(1f)
        val boxH = svBox.getHeight().coerceAtLeast(1f)
        saturation = (relativeX / boxW).coerceIn(0f, 1f)
        brightness = (1f - (relativeY / boxH)).coerceIn(0f, 1f)
        commitHsvChange()
    }

    private fun updateHueFromMouse(relativeY: Float) {
        val barH = hueBar.getHeight().coerceAtLeast(1f)
        hue = ((relativeY / barH).coerceIn(0f, 0.9999f)) * 360f
        commitHsvChange()
    }

    private fun commitHsvChange() {
        val nextRgb = NameStyle.hsvToRgb(hue, saturation, brightness)
        currentRgb = nextRgb
        updateVisuals(updateHexText = true)
        commitSelectedColor(currentRgb)
    }

    private fun commitSelectedColor(rgb: Int) {
        val idx = selectedIndex.coerceIn(0, colors.lastIndex)
        colors[idx] = rgb and NameStyle.RGB_MASK
        stopBar.updateColor(idx, colors[idx])
        onColorsChange(colors.toList())
    }

    private fun toDisabledColor(color: Color): Color {
        val r = color.red
        val g = color.green
        val b = color.blue
        val gray = 0.299f * r + 0.587f * g + 0.114f * b
        val dr = gray + (r - gray) * 0.22f
        val dg = gray + (g - gray) * 0.22f
        val db = gray + (b - gray) * 0.22f
        val outR = (44f + dr * 0.26f).toInt().coerceIn(0, 255)
        val outG = (46f + dg * 0.26f).toInt().coerceIn(0, 255)
        val outB = (53f + db * 0.26f).toInt().coerceIn(0, 255)
        return Color(outR, outG, outB)
    }

    private fun updateVisuals(updateHexText: Boolean = false) {
        if (!::svHueLayer.isInitialized) return

        val pureHue = Color(NameStyle.hsvToRgb(hue, 1f, 1f))
        if (isEnabled) {
            svHueLayer.setStartColor(Color.WHITE)
            svHueLayer.setEndColor(pureHue)
            svDarkLayer.setEndColor(Color.BLACK)
            for (i in hueSegments.indices) {
                hueSegments[i].setStartColor(HUE_STOPS[i])
                hueSegments[i].setEndColor(HUE_STOPS[i + 1])
            }
        } else {
            svHueLayer.setStartColor(toDisabledColor(Color.WHITE))
            svHueLayer.setEndColor(toDisabledColor(pureHue))
            svDarkLayer.setEndColor(UIScheme.cosmeticsPickerDarkEndDisabled)
            for (i in hueSegments.indices) {
                hueSegments[i].setStartColor(toDisabledColor(HUE_STOPS[i]))
                hueSegments[i].setEndColor(toDisabledColor(HUE_STOPS[i + 1]))
            }
        }

        svFrame.setColor((if (isEnabled) UIScheme.cosmeticsPickerFrameBorder else UIScheme.cosmeticsSlotBorderDisabled).toConstraint())
        hueFrame.setColor((if (isEnabled) UIScheme.cosmeticsPickerFrameBorder else UIScheme.cosmeticsSlotBorderDisabled).toConstraint())
        swatchBorder.setColor((if (isEnabled) UIScheme.cosmeticsPickerSwatchBorder else UIScheme.cosmeticsSlotBorderDisabled).toConstraint())

        svCursor.constrain {
            x = (saturation * 100f).percent() - (SV_CURSOR_SIZE / 2f).pixels()
            y = ((1f - brightness) * 100f).percent() - (SV_CURSOR_SIZE / 2f).pixels()
            color = (if (isEnabled) Color.WHITE else UIScheme.disabledTextColor).toConstraint()
        }
        svCursorInner.setColor((if (isEnabled) UIScheme.cosmeticsPickerCursorInner else UIScheme.cosmeticsPickerCursorInnerDisabled).toConstraint())

        hueCursor.constrain {
            y = ((hue / 360f) * 100f).percent() - (HUE_CURSOR_HEIGHT / 2f).pixels()
            color = (if (isEnabled) Color.WHITE else UIScheme.disabledTextColor).toConstraint()
        }

        swatchPreview.constrain {
            color = if (isEnabled) Color(currentRgb).toConstraint() else UIScheme.disabledColor.toConstraint()
        }
        hexLabel.setColor((if (isEnabled) UIScheme.secondaryTextColor else UIScheme.disabledTextColor).toConstraint())

        if (updateHexText) {
            suppressHexCallback = true
            try {
                hexInput.setText(NameStyle.formatHex(currentRgb), triggerOnChange = false)
            } finally {
                suppressHexCallback = false
            }
        }
    }
}