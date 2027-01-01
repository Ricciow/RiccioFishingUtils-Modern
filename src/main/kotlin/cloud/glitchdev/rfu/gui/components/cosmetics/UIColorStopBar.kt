package cloud.glitchdev.rfu.gui.components.cosmetics

import cloud.glitchdev.rfu.gui.UIScheme
import cloud.glitchdev.rfu.gui.UIScheme.increaseOpacity
import cloud.glitchdev.rfu.gui.components.UIButton
import cloud.glitchdev.rfu.gui.components.colors
import cloud.glitchdev.rfu.model.cosmetics.NameStyle
import cloud.glitchdev.rfu.utils.gui.setHidden
import gg.essential.elementa.components.UIContainer
import gg.essential.elementa.components.UIRoundedRectangle
import gg.essential.elementa.components.UIText
import gg.essential.elementa.constraints.CenterConstraint
import gg.essential.elementa.constraints.SiblingConstraint
import gg.essential.elementa.constraints.TextAspectConstraint
import gg.essential.elementa.constraints.XConstraint
import gg.essential.elementa.dsl.childOf
import gg.essential.elementa.dsl.constrain
import gg.essential.elementa.dsl.max
import gg.essential.elementa.dsl.minus
import gg.essential.elementa.dsl.percent
import gg.essential.elementa.dsl.pixels
import gg.essential.elementa.dsl.toConstraint
import java.awt.Color
import kotlin.math.abs

class UIColorStopBar(
    private val onSelect: (Int) -> Unit,
    private val onReorder: (fromIndex: Int, toIndex: Int) -> Unit,
    private val onAdd: () -> Unit,
    private val onRemove: () -> Unit
) : UIContainer() {
    companion object {
        private const val STOP_GAP = 3f
        private const val DRAG_THRESHOLD = 3f
    }

    private data class ChipVisual(
        val frame: UIRoundedRectangle,
        val inner: UIRoundedRectangle,
        val content: UIContainer,
        val swatch: UIRoundedRectangle,
        val hexLabel: UIText?
    )

    private val colors = mutableListOf(NameStyle.DEFAULT_PRIMARY_RGB)
    private var selectedIndex = 0
    private var multiColor = false
    private var isEnabled = true

    private lateinit var chipsContainer: UIContainer
    private lateinit var addButton: UIButton
    private lateinit var removeButton: UIButton
    private val chips = mutableListOf<ChipVisual>()
    private var draggingChip: ChipVisual? = null
    private var dragCandidateIndex: Int? = null
    var isDragging: Boolean = false
        private set
    private var dragStartMouseX = 0f
    private var dragGrabOffsetX = 0f
    private var hoveredIndex: Int? = null

    init {
        create()
    }

    private fun create() {
        chipsContainer = UIContainer().constrain {
            x = 0.pixels()
            y = 0.pixels()
            width = 100.percent()
            height = 100.percent()
        }.apply {
            onMouseClick { event ->
                if (event.mouseButton != 0 || !isEnabled) return@onMouseClick
                val hitIndex = findChipIndexAt(event.absoluteX) ?: return@onMouseClick
                event.stopPropagation()

                selectedIndex = hitIndex
                cancelDrag(refresh = false)
                if (multiColor && colors.size > 1 && hitIndex in chips.indices) {
                    val chipFrame = chips[hitIndex].frame
                    dragCandidateIndex = hitIndex
                    dragStartMouseX = event.absoluteX
                    dragGrabOffsetX = (event.absoluteX - chipFrame.getLeft()).coerceIn(0f, chipFrame.getWidth())
                }

                refreshVisuals()
                onSelect(hitIndex)
            }
            onMouseDrag { mouseX, _, mouseButton ->
                if (mouseButton != 0) return@onMouseDrag
                val currentIndex = dragCandidateIndex ?: return@onMouseDrag
                if (!isEnabled || !multiColor || colors.size <= 1 || currentIndex !in colors.indices) {
                    cancelDrag()
                    return@onMouseDrag
                }

                val absoluteMouseX = getLeft() + mouseX
                if (!isDragging) {
                    if (abs(absoluteMouseX - dragStartMouseX) < DRAG_THRESHOLD) {
                        return@onMouseDrag
                    }
                    isDragging = true
                }

                updateDrag(mouseX)
            }
            onMouseRelease {
                if (dragCandidateIndex != null || isDragging) {
                    cancelDrag()
                }
            }
        } childOf this

        addButton = UIButton("+", radiusProps = 3f, baseTextScale = 1.0f) {
            onAdd()
        }.colors {
            primaryColor = UIScheme.cosmeticsCardBg.toConstraint()
            hoverColor = UIScheme.cosmeticsCardHoverBg.toConstraint()
            disabledColor = UIScheme.cosmeticsIconDisabledBg.toConstraint()
            textColor = UIScheme.primaryTextColor.toConstraint()
            secondaryTextColor = UIScheme.cosmeticsIconDisabledText.toConstraint()
        }.constrain {
            x = 0.pixels(alignOpposite = true)
            y = 0.pixels()
            width = 17.pixels()
            height = 100.percent()
        } childOf this

        removeButton = UIButton("-", radiusProps = 3f, baseTextScale = 1.0f) {
            onRemove()
        }.colors {
            primaryColor = UIScheme.cosmeticsCardBg.toConstraint()
            hoverColor = UIScheme.cosmeticsCardHoverBg.toConstraint()
            disabledColor = UIScheme.cosmeticsIconDisabledBg.toConstraint()
            textColor = UIScheme.primaryTextColor.toConstraint()
            secondaryTextColor = UIScheme.cosmeticsIconDisabledText.toConstraint()
        }.constrain {
            x = 20.pixels(alignOpposite = true)
            y = 0.pixels()
            width = 17.pixels()
            height = 100.percent()
        } childOf this
    }

    fun setState(
        colors: List<Int>,
        selectedIndex: Int,
        multiColor: Boolean,
        enabled: Boolean,
        canAdd: Boolean,
        canRemove: Boolean,
        rebuild: Boolean
    ) {
        val multiChanged = multiColor != this.multiColor
        addButton.setHidden(!multiColor)
        removeButton.setHidden(!multiColor)
        addButton.disabled = !canAdd
        removeButton.disabled = !canRemove
        if (multiChanged || rebuild) {
            chipsContainer.constrain {
                width = if (multiColor) max(20.pixels(), 100.percent() - 40.pixels()) else 100.percent()
            }
        }

        if (!enabled || !multiColor) {
            cancelDrag(refresh = false)
        } else if (isDragging && !rebuild) {
            return
        }

        this.colors.clear()
        this.colors.addAll(colors.ifEmpty { listOf(NameStyle.DEFAULT_PRIMARY_RGB) })
        this.multiColor = multiColor
        this.isEnabled = enabled
        val visibleCount = visibleStopCount()
        this.selectedIndex = if (enabled) selectedIndex.coerceIn(0, visibleCount - 1) else 0

        if (rebuild || chips.size != visibleCount) {
            rebuildChips()
        } else {
            refreshVisuals()
        }
    }

    fun updateColor(index: Int, rgb: Int) {
        val clean = rgb and NameStyle.RGB_MASK
        if (index in colors.indices) {
            colors[index] = clean
        }
        chips.getOrNull(index)?.let { chip ->
            if (isEnabled) {
                chip.swatch.setColor(Color(clean).toConstraint())
            }
            chip.hexLabel?.setText(NameStyle.formatHex(clean))
        }
    }

    fun cancelDrag(refresh: Boolean = true) {
        val wasDragging = isDragging
        dragCandidateIndex = null
        isDragging = false
        if (wasDragging) {
            hoveredIndex = null
        }
        draggingChip?.frame?.setHidden(true)
        if (refresh) {
            refreshVisuals()
        }
    }

    private fun visibleStopCount(): Int =
        if (multiColor) colors.size.coerceAtLeast(1) else 1

    private fun findChipIndexAt(absoluteX: Float): Int? {
        for (i in chips.indices) {
            val frame = chips[i].frame
            if (absoluteX >= frame.getLeft() && absoluteX <= frame.getRight()) {
                return i
            }
        }
        return null
    }

    private fun updateDrag(mouseXInContainer: Float) {
        val count = colors.size
        if (count <= 1) {
            cancelDrag()
            return
        }
        val containerWidth = chipsContainer.getWidth().coerceAtLeast(1f)
        val chipWidth = ((containerWidth - STOP_GAP * (count - 1)) / count.toFloat()).coerceAtLeast(1f)
        val maxX = (containerWidth - chipWidth).coerceAtLeast(0f)
        val floatingX = (mouseXInContainer - dragGrabOffsetX).coerceIn(0f, maxX)

        val step = chipWidth + STOP_GAP
        val draggedCenterX = floatingX + chipWidth / 2f
        val targetIndex = ((draggedCenterX + STOP_GAP / 2f) / step).toInt().coerceIn(0, count - 1)

        val currentIndex = dragCandidateIndex ?: return
        if (targetIndex != currentIndex) {
            val moved = colors.removeAt(currentIndex)
            colors.add(targetIndex, moved)
            dragCandidateIndex = targetIndex
            selectedIndex = targetIndex
            onReorder(currentIndex, targetIndex)
        }

        refreshVisuals()

        val draggedRgb = colors.getOrElse(selectedIndex) { NameStyle.DEFAULT_PRIMARY_RGB }
        draggingChip?.let { visual ->
            visual.frame.constrain {
                x = floatingX.pixels()
            }
            visual.swatch.setColor(Color(draggedRgb).toConstraint())
            visual.hexLabel?.setText(NameStyle.formatHex(draggedRgb))
            visual.frame.setHidden(false)
        }
    }

    private fun createChipVisual(
        visibleCount: Int,
        rgb: Int,
        xConstraint: XConstraint
    ): ChipVisual {
        val frame = UIRoundedRectangle(3f).constrain {
            x = xConstraint
            y = 0.pixels()
            width = (100f / visibleCount).percent() - ((STOP_GAP * (visibleCount - 1)) / visibleCount).pixels()
            height = 100.percent()
            color = UIScheme.cosmeticsSlotBorderIdle.toConstraint()
        } childOf chipsContainer

        val inner = UIRoundedRectangle(2f).constrain {
            x = CenterConstraint()
            y = CenterConstraint()
            width = 100.percent() - 2.pixels()
            height = 100.percent() - 2.pixels()
            color = (if (isEnabled) UIScheme.cosmeticsCardBg else UIScheme.cosmeticsIconDisabledBg).toConstraint()
        } childOf frame

        val content = UIContainer().constrain {
            x = 0.pixels()
            y = 0.pixels()
            width = 100.percent()
            height = 100.percent()
        } childOf inner

        val swatch = UIRoundedRectangle(2f).constrain {
            x = if (visibleCount <= 3) 4.pixels() else CenterConstraint()
            y = CenterConstraint()
            width = if (visibleCount <= 3) 10.pixels() else 100.percent() - 4.pixels()
            height = 10.pixels()
            color = (if (isEnabled) Color(rgb) else UIScheme.disabledColor).toConstraint()
        } childOf content

        val hexLabel = if (visibleCount <= 3) {
            UIText(NameStyle.formatHex(rgb)).constrain {
                x = SiblingConstraint(4f)
                y = CenterConstraint()
                width = TextAspectConstraint()
                height = (9f * 0.72f).pixels()
                color = (if (isEnabled) UIScheme.primaryTextColor else UIScheme.disabledTextColor).toConstraint()
            } childOf content
        } else {
            null
        }

        return ChipVisual(frame, inner, content, swatch, hexLabel)
    }

    private fun refreshVisuals() {
        val activeIndex = if (isEnabled && chips.isNotEmpty()) {
            selectedIndex.coerceIn(0, chips.lastIndex)
        } else {
            0
        }

        for (i in chips.indices) {
            val chip = chips[i]
            val rgb = colors.getOrElse(i) { NameStyle.DEFAULT_PRIMARY_RGB }
            val isPlaceholder = isDragging && dragCandidateIndex == i
            val isSelected = !isDragging && i == activeIndex
            val isHovered = !isDragging && hoveredIndex == i

            chip.frame.setColor(
                when {
                    !isEnabled -> UIScheme.cosmeticsSlotBorderDisabled
                    isPlaceholder -> UIScheme.pfWindowSeparator.increaseOpacity(140)
                    isSelected -> UIScheme.pfWindowSeparator
                    else -> UIScheme.cosmeticsSlotBorderIdle
                }.toConstraint()
            )
            chip.inner.setColor(
                when {
                    !isEnabled -> UIScheme.cosmeticsIconDisabledBg
                    isPlaceholder -> UIScheme.cosmeticsPreviewBg
                    isHovered -> UIScheme.cosmeticsCardHoverBg
                    else -> UIScheme.cosmeticsCardBg
                }.toConstraint()
            )
            chip.content.setHidden(isPlaceholder)
            chip.swatch.setColor((if (isEnabled) Color(rgb) else UIScheme.disabledColor).toConstraint())
            chip.hexLabel?.setText(NameStyle.formatHex(rgb))
            chip.hexLabel?.setColor((if (isEnabled) UIScheme.primaryTextColor else UIScheme.disabledTextColor).toConstraint())
        }
    }

    private fun rebuildChips() {
        cancelDrag(refresh = false)
        hoveredIndex = null
        chipsContainer.clearChildren()
        chips.clear()
        draggingChip = null

        val visibleCount = visibleStopCount()
        for (i in 0 until visibleCount) {
            val rgb = colors.getOrElse(i) { NameStyle.DEFAULT_PRIMARY_RGB }
            val chip = createChipVisual(
                visibleCount = visibleCount,
                rgb = rgb,
                xConstraint = if (i == 0) 0.pixels() else SiblingConstraint(STOP_GAP)
            )
            chip.frame.onMouseEnter {
                hoveredIndex = i
                if (!isDragging) {
                    refreshVisuals()
                }
            }.onMouseLeave {
                if (hoveredIndex == i) {
                    hoveredIndex = null
                    if (!isDragging) {
                        refreshVisuals()
                    }
                }
            }
            chips.add(chip)
        }

        if (isEnabled && multiColor && visibleCount > 1) {
            val dragChip = createChipVisual(
                visibleCount = visibleCount,
                rgb = colors.firstOrNull() ?: NameStyle.DEFAULT_PRIMARY_RGB,
                xConstraint = 0.pixels()
            )
            dragChip.frame.setColor(UIScheme.pfWindowSeparator.toConstraint())
            dragChip.inner.setColor(UIScheme.cosmeticsActiveBg.toConstraint())
            dragChip.frame.setHidden(true)
            draggingChip = dragChip
        }

        refreshVisuals()
    }
}
