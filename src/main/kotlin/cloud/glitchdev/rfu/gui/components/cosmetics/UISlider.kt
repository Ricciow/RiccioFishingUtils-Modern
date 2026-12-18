package cloud.glitchdev.rfu.gui.components.cosmetics

import cloud.glitchdev.rfu.gui.UIScheme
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
import gg.essential.elementa.dsl.toConstraint
import java.awt.Color
import kotlin.math.roundToInt

class UISlider(
    private val label: String,
    private val minValue: Int,
    private val maxValue: Int,
    private val step: Int = 1,
    initialValue: Int,
    private val formatValue: (Int) -> String = { it.toString() },
    var onValueChange: (Int) -> Unit = {}
) : UIContainer() {
    companion object {
        private const val THUMB_SIZE = 9f
    }

    private var currentValue = initialValue.coerceIn(minValue, maxValue)
    private var isDragging = false

    var isEnabled = true
        set(value) {
            field = value
            if (!value) isDragging = false
            updateVisuals()
        }

    private lateinit var labelText: UIText
    private lateinit var valueText: UIText
    private lateinit var trackHitbox: UIContainer
    private lateinit var trackFill: UIRoundedRectangle
    private lateinit var thumb: UIRoundedRectangle

    init {
        create()
        updateVisuals()
    }

    fun getValue(): Int = currentValue

    fun setValue(value: Int, notify: Boolean = false) {
        val clamped = snap(value)
        currentValue = clamped
        updateVisuals()
        if (notify) {
            onValueChange(currentValue)
        }
    }

    private fun create() {
        constrain {
            height = 16.pixels()
        }

        labelText = UIText(label).constrain {
            x = 0.pixels()
            y = CenterConstraint()
            width = TextAspectConstraint()
            height = (9f * 0.8f).pixels()
            color = UIScheme.secondaryTextColor.toConstraint()
        } childOf this

        trackHitbox = UIContainer().constrain {
            x = SiblingConstraint(5f)
            y = CenterConstraint()
            width = max(18.pixels(), FillConstraint() - 26.pixels())
            height = 100.percent()
        } childOf this

        val trackBg = UIRoundedRectangle(2.5f).constrain {
            x = 0.pixels()
            y = CenterConstraint()
            width = 100.percent()
            height = 5.pixels()
            color = UIScheme.cosmeticsSliderTrackBg.toConstraint()
        } childOf trackHitbox

        trackFill = UIRoundedRectangle(2.5f).constrain {
            x = 0.pixels()
            y = 0.pixels()
            width = 0.percent()
            height = 100.percent()
            color = UIScheme.pfWindowSeparator.toConstraint()
        } childOf trackBg

        thumb = UIRoundedRectangle(THUMB_SIZE / 2f).constrain {
            x = 0.pixels()
            y = CenterConstraint()
            width = THUMB_SIZE.pixels()
            height = THUMB_SIZE.pixels()
            color = Color.WHITE.toConstraint()
        } childOf trackHitbox

        valueText = UIText(formatValue(currentValue)).constrain {
            x = 0.pixels(alignOpposite = true)
            y = CenterConstraint()
            width = TextAspectConstraint()
            height = (9f * 0.8f).pixels()
            color = UIScheme.primaryTextColor.toConstraint()
        } childOf this

        trackHitbox.onMouseClick { event ->
            if (!isEnabled) return@onMouseClick
            event.stopPropagation()
            isDragging = true
            updateFromMouse(event.relativeX)
        }.onMouseDrag { mouseX, _, mouseButton ->
            if (!isEnabled || mouseButton != 0 || !isDragging) return@onMouseDrag
            updateFromMouse(mouseX)
        }.onMouseRelease {
            isDragging = false
        }
    }

    private fun updateFromMouse(relativeX: Float) {
        val width = trackHitbox.getWidth().coerceAtLeast(1f)
        val fraction = (relativeX / width).coerceIn(0f, 1f)
        val raw = minValue + (maxValue - minValue) * fraction
        val snapped = snap(raw.roundToInt())
        if (snapped != currentValue) {
            currentValue = snapped
            updateVisuals()
            onValueChange(currentValue)
        }
    }

    private fun snap(value: Int): Int {
        val safeStep = step.coerceAtLeast(1)
        val offset = ((value - minValue).toFloat() / safeStep).roundToInt() * safeStep
        return (minValue + offset).coerceIn(minValue, maxValue)
    }

    private fun updateVisuals() {
        if (!::trackFill.isInitialized) return
        val span = (maxValue - minValue).coerceAtLeast(1)
        val fraction = ((currentValue - minValue).toFloat() / span.toFloat()).coerceIn(0f, 1f)

        trackFill.constrain {
            width = (fraction * 100f).percent()
            color = (if (isEnabled) UIScheme.pfWindowSeparator else UIScheme.cosmeticsSliderTrackDisabled).toConstraint()
        }
        thumb.constrain {
            x = (fraction * 100f).percent() - (THUMB_SIZE / 2f).pixels()
            color = (if (isEnabled) Color.WHITE else UIScheme.disabledTextColor).toConstraint()
        }
        labelText.setColor((if (isEnabled) UIScheme.secondaryTextColor else UIScheme.disabledTextColor).toConstraint())
        valueText.setText(formatValue(currentValue))
        valueText.setColor((if (isEnabled) UIScheme.primaryTextColor else UIScheme.disabledTextColor).toConstraint())
    }
}