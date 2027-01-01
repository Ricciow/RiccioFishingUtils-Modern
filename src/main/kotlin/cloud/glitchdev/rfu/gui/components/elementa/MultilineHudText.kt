package cloud.glitchdev.rfu.gui.components.elementa

import cloud.glitchdev.rfu.constants.ui.TextAlignment
import cloud.glitchdev.rfu.gui.window.HudWindow
import gg.essential.elementa.UIComponent
import gg.essential.elementa.components.UIContainer
import gg.essential.elementa.components.UIText
import gg.essential.elementa.constraints.ChildBasedMaxSizeConstraint
import gg.essential.elementa.constraints.ChildBasedSizeConstraint
import gg.essential.elementa.constraints.ScaledTextConstraint
import gg.essential.elementa.constraints.SiblingConstraint
import gg.essential.elementa.constraints.TextAspectConstraint
import gg.essential.elementa.dsl.childOf
import gg.essential.elementa.dsl.constrain
import gg.essential.elementa.dsl.pixels
import gg.essential.elementa.dsl.toConstraint
import java.awt.Color

class MultilineHudText(private var scale: Float) : UIContainer() {
    data class HudLine(val text: String, val color: Color = Color.WHITE)

    private var lines: MutableList<UIComponent> = mutableListOf()
    private var currentText: String = ""
    private var lastHudLines: List<HudLine> = emptyList()
    private var lastAlignment: TextAlignment? = null
    private var lastAllWhite: Boolean = false
    private var managedUiTexts: Boolean = true

    init {
        constrain {
            width = ChildBasedMaxSizeConstraint()
            height = ChildBasedSizeConstraint()
        }
    }

    fun setLines(hudLines: List<HudLine>, alignment: TextAlignment = TextAlignment.LEFT) {
        if (managedUiTexts && lastAlignment == alignment && hudLines == lastHudLines) return

        val alignmentChanged = lastAlignment != alignment
        val oldLines = lastHudLines

        if (!managedUiTexts) {
            lines.forEach { removeChild(it) }
            lines.clear()
            managedUiTexts = true
        }

        while (lines.size > hudLines.size) {
            val removed = lines.removeAt(lines.lastIndex)
            removeChild(removed)
        }

        for ([i, element] in lines.withIndex()) {
            val uiText = element as UIText
            (val text, val color) = hudLines[i]
            val oldLine = oldLines.getOrNull(i)
            if (oldLine == null || oldLine.text != text) {
                uiText.setText(text)
            }
            if (alignmentChanged || oldLine == null || oldLine.color != color) {
                uiText.constrain {
                    if (alignmentChanged) x = alignment.toXConstraint()
                    if (oldLine == null || oldLine.color != color) {
                        this.color = color.toConstraint()
                    }
                }
            }
        }

        for (i in lines.size until hudLines.size) {
            (val text, val color) = hudLines[i]
            val uiText = UIText(text).constrain {
                x = alignment.toXConstraint()
                y = SiblingConstraint()
                width = ScaledTextConstraint(scale)
                height = TextAspectConstraint()
                this.color = color.toConstraint()
            } childOf this
            lines.add(uiText)
        }

        currentText = hudLines.joinToString("\n") { it.text }
        lastHudLines = hudLines.toList()
        lastAlignment = alignment
        lastAllWhite = hudLines.all { it.color == Color.WHITE }
        HudWindow.markHudDirty()
    }

    fun setText(value: String, alignment: TextAlignment = TextAlignment.LEFT) {
        if (managedUiTexts && lastAlignment == alignment && lastAllWhite && value == currentText) return
        if (value.isEmpty()) {
            setLines(emptyList(), alignment)
        } else {
            setLines(value.split("\n").map { HudLine(it) }, alignment)
        }
    }

    fun clearLines() {
        if (lines.isEmpty() && currentText.isEmpty()) return
        lines.forEach { removeChild(it) }
        lines.clear()
        currentText = ""
        lastHudLines = emptyList()
        lastAlignment = null
        lastAllWhite = false
        managedUiTexts = true
        HudWindow.markHudDirty()
    }

    fun addLine(text: String, index: Int? = null) {
        val uiText = UIText(text).constrain {
            x = 0.pixels()
            y = SiblingConstraint()
            width = ScaledTextConstraint(scale)
            height = TextAspectConstraint()
        } childOf this
        if (index != null) {
            lines.add(index, uiText)
        } else {
            lines.add(uiText)
        }
        managedUiTexts = false
        lastHudLines = emptyList()
        lastAlignment = null
        lastAllWhite = false
        HudWindow.markHudDirty()
    }

    fun addLine(line: UIComponent, index: Int? = null) {
        line.constrain {
            x = 0.pixels()
            y = SiblingConstraint()
        } childOf this
        if (index != null) {
            lines.add(index, line)
        } else {
            lines.add(line)
        }
        managedUiTexts = false
        lastHudLines = emptyList()
        lastAlignment = null
        lastAllWhite = false
        HudWindow.markHudDirty()
    }

    fun getText(): String = currentText

    fun updateScale(newScale: Float) {
        if (scale == newScale) return
        scale = newScale
        lines.forEach { line ->
            line.constrain {
                width = ScaledTextConstraint(scale)
            }
        }
        HudWindow.markHudDirty()
    }
}
