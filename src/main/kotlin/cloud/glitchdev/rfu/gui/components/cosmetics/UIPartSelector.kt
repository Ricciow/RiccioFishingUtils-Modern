package cloud.glitchdev.rfu.gui.components.cosmetics

import cloud.glitchdev.rfu.gui.UIScheme
import cloud.glitchdev.rfu.gui.components.checkbox.UICheckbox
import cloud.glitchdev.rfu.model.cosmetics.CosmeticColorTarget
import cloud.glitchdev.rfu.model.cosmetics.CosmeticPartFlags
import cloud.glitchdev.rfu.model.cosmetics.NameStyle
import cloud.glitchdev.rfu.model.cosmetics.PlayerCosmeticSelection
import cloud.glitchdev.rfu.utils.gui.setHidden
import gg.essential.elementa.UIComponent
import gg.essential.elementa.components.UIContainer
import gg.essential.elementa.components.UIRoundedRectangle
import gg.essential.elementa.components.UIText
import gg.essential.elementa.constraints.CenterConstraint
import gg.essential.elementa.constraints.SiblingConstraint
import gg.essential.elementa.constraints.TextAspectConstraint
import gg.essential.elementa.dsl.childOf
import gg.essential.elementa.dsl.constrain
import gg.essential.elementa.dsl.minus
import gg.essential.elementa.dsl.percent
import gg.essential.elementa.dsl.pixels
import gg.essential.elementa.dsl.toConstraint
import java.awt.Color

class UIPartSelector(
    private val onSelectTarget: (CosmeticColorTarget) -> Unit,
    private val onTogglePart: (CosmeticColorTarget, Boolean) -> Unit,
    private val onResetPartStyle: (CosmeticColorTarget) -> Boolean,
    private val onToggleSyncColor: (Boolean) -> Unit
) : UIContainer() {
    companion object {
        private const val GRID_HEIGHT = 58f
        private const val CONTROL_BAR_GAP = 4f
        private const val CONTROL_BAR_HEIGHT = 14f
        private val PART_ROWS = listOf(
            CosmeticColorTarget.NAME to CosmeticColorTarget.EMBLEM,
            CosmeticColorTarget.LEVEL to CosmeticColorTarget.LEVEL_BRACKETS,
            CosmeticColorTarget.RANK to CosmeticColorTarget.RANK_PLUS
        )
    }

    private data class PartCardUi(
        val frame: UIRoundedRectangle,
        val bg: UIRoundedRectangle,
        val checkbox: UICheckbox?,
        val modeSwatch: UIRoundedRectangle,
        val modeLabel: UIText
    )

    private val partCards = LinkedHashMap<CosmeticColorTarget, PartCardUi>()
    private lateinit var partControlBar: UIContainer
    private lateinit var partControlLabel: UIText
    private lateinit var partSyncCheckbox: UICheckbox

    init {
        create()
    }

    private fun create() {
        constrain {
            height = GRID_HEIGHT.pixels()
        }

        val partsGrid = UIContainer().constrain {
            x = 0.pixels()
            y = 0.pixels()
            width = 100.percent()
            height = GRID_HEIGHT.pixels()
        } childOf this

        PART_ROWS.forEachIndexed { rowIdx, [leftTarget, rightTarget] ->
            val row = UIContainer().constrain {
                x = 0.pixels()
                y = (rowIdx * 20).pixels()
                width = 100.percent()
                height = 18.pixels()
            } childOf partsGrid
            partCards[leftTarget] = createPartCard(row, leftTarget, alignRight = false)
            partCards[rightTarget] = createPartCard(row, rightTarget, alignRight = true)
        }

        partControlBar = UIContainer().constrain {
            x = 0.pixels()
            y = SiblingConstraint(CONTROL_BAR_GAP)
            width = 100.percent()
            height = CONTROL_BAR_HEIGHT.pixels()
        } childOf this

        partControlLabel = UIText("Editing: Name").constrain {
            x = 0.pixels()
            y = CenterConstraint()
            width = TextAspectConstraint()
            height = (9f * 0.78f).pixels()
            color = UIScheme.secondaryTextColor.toConstraint()
        } childOf partControlBar

        partSyncCheckbox = UICheckbox("Sync Color", defaultState = true) { checked ->
            onToggleSyncColor(checked)
        }.constrain {
            x = 52.percent()
            y = CenterConstraint()
            width = 48.percent()
            height = 100.percent()
        } childOf partControlBar

        partControlBar.setHidden(true)
    }

    private fun createPartCard(
        parent: UIComponent,
        target: CosmeticColorTarget,
        alignRight: Boolean
    ): PartCardUi {
        val frame = UIRoundedRectangle(3f).constrain {
            x = if (alignRight) 0.pixels(alignOpposite = true) else 0.pixels()
            y = 0.pixels()
            width = 50.percent() - 2.pixels()
            height = 100.percent()
            color = UIScheme.cosmeticsSlotBorderIdle.toConstraint()
        }.apply {
            onMouseClick { event ->
                event.stopPropagation()
                onSelectTarget(target)
            }
        } childOf parent

        val bg = UIRoundedRectangle(2f).constrain {
            x = CenterConstraint()
            y = CenterConstraint()
            width = 100.percent() - 2.pixels()
            height = 100.percent() - 2.pixels()
            color = UIScheme.cosmeticsCardBg.toConstraint()
        } childOf frame

        val isName = target == CosmeticColorTarget.NAME
        val checkbox = if (isName) {
            UIText("Name").constrain {
                x = 6.pixels()
                y = CenterConstraint()
                width = TextAspectConstraint()
                height = (9f * 0.8f).pixels()
                color = UIScheme.primaryTextColor.toConstraint()
            } childOf bg
            null
        } else {
            val cb = UICheckbox("", defaultState = false) { checked ->
                onTogglePart(target, checked)
            }.apply {
                onMouseClick { event ->
                    event.stopPropagation()
                }
            }.constrain {
                x = 3.pixels()
                y = CenterConstraint()
                width = 12.pixels()
                height = 12.pixels()
            } childOf bg

            UIText(target.label).constrain {
                x = 17.pixels()
                y = CenterConstraint()
                width = TextAspectConstraint()
                height = (9f * 0.78f).pixels()
                color = UIScheme.primaryTextColor.toConstraint()
            } childOf bg
            cb
        }

        val modeBtn = UIRoundedRectangle(2f).constrain {
            x = 3.pixels(alignOpposite = true)
            y = CenterConstraint()
            width = 42.pixels()
            height = 12.pixels()
            color = UIScheme.cosmeticsPreviewBg.toConstraint()
        }.apply {
            onMouseClick { event ->
                event.stopPropagation()
                if (!isName && event.mouseButton == 1 && onResetPartStyle(target)) {
                    return@onMouseClick
                }
                onSelectTarget(target)
            }
        } childOf bg

        val modeSwatch = UIRoundedRectangle(1.5f).constrain {
            x = 3.pixels()
            y = CenterConstraint()
            width = 7.pixels()
            height = 7.pixels()
            color = Color(NameStyle.DEFAULT_PRIMARY_RGB).toConstraint()
        } childOf modeBtn

        val modeLabel = UIText(if (isName) "Edit" else "Orig").constrain {
            x = CenterConstraint()
            y = CenterConstraint()
            width = TextAspectConstraint()
            height = (9f * 0.65f).pixels()
            color = UIScheme.secondaryTextColor.toConstraint()
        } childOf modeBtn

        return PartCardUi(frame, bg, checkbox, modeSwatch, modeLabel)
    }

    fun sync(
        draft: PlayerCosmeticSelection,
        activeTarget: CosmeticColorTarget,
        isCustomTab: Boolean,
        defaultRgb: Int
    ) {
        val primaryRgb = draft.colors.firstOrNull() ?: defaultRgb
        for ((target, card) in partCards) {
            val isSelected = activeTarget == target
            card.frame.setColor(
                when {
                    !isCustomTab -> UIScheme.cosmeticsSlotBorderDisabled
                    isSelected -> UIScheme.pfWindowSeparator
                    else -> UIScheme.cosmeticsSlotBorderIdle
                }.toConstraint()
            )
            card.bg.setColor(
                (if (isSelected && isCustomTab) UIScheme.cosmeticsActiveBg else UIScheme.cosmeticsCardBg).toConstraint()
            )

            if (target == CosmeticColorTarget.NAME) {
                val showSwatch = draft.effect.usesColors
                card.modeSwatch.setHidden(!showSwatch)
                if (showSwatch) {
                    card.modeSwatch.setColor(Color(primaryRgb and NameStyle.RGB_MASK).toConstraint())
                    card.modeLabel.setText(NameStyle.formatHex(primaryRgb))
                    card.modeLabel.constrain { x = SiblingConstraint(2f) }
                } else {
                    card.modeLabel.setText("RGB")
                    card.modeLabel.constrain { x = CenterConstraint() }
                }
                card.modeLabel.setColor((if (isCustomTab) UIScheme.primaryTextColor else UIScheme.disabledTextColor).toConstraint())
                continue
            }

            val enabled = CosmeticPartFlags.has(draft.flags, target.enabledBit)
            val partStyle = if (enabled) target.key?.let { draft.parts?.get(it) } else null
            card.checkbox?.isEnabled = isCustomTab
            card.checkbox?.state = enabled

            if (partStyle != null) {
                val showSwatch = partStyle.effect.usesColors
                card.modeSwatch.setHidden(!showSwatch)
                if (showSwatch) {
                    val rgb = partStyle.colors.firstOrNull() ?: primaryRgb
                    card.modeSwatch.setColor(Color(rgb and NameStyle.RGB_MASK).toConstraint())
                    card.modeLabel.setText(NameStyle.formatHex(rgb))
                    card.modeLabel.constrain { x = SiblingConstraint(2f) }
                } else {
                    card.modeLabel.setText("RGB")
                    card.modeLabel.constrain { x = CenterConstraint() }
                }
                card.modeLabel.setColor((if (isCustomTab) UIScheme.primaryTextColor else UIScheme.disabledTextColor).toConstraint())
            } else {
                card.modeSwatch.setHidden(true)
                card.modeLabel.setText(if (enabled) "Sync" else "Orig")
                card.modeLabel.constrain { x = CenterConstraint() }
                card.modeLabel.setColor(
                    (when {
                        !isCustomTab -> UIScheme.disabledTextColor
                        enabled -> UIScheme.primaryTextColor
                        else -> UIScheme.secondaryTextColor
                    }).toConstraint()
                )
            }
        }

        val editingName = activeTarget == CosmeticColorTarget.NAME
        val activeTargetEnabled = editingName || CosmeticPartFlags.has(draft.flags, activeTarget.enabledBit)
        val canEditTarget = isCustomTab && activeTargetEnabled

        partControlBar.setHidden(editingName)
        constrain {
            height = (if (editingName) GRID_HEIGHT else GRID_HEIGHT + CONTROL_BAR_GAP + CONTROL_BAR_HEIGHT).pixels()
        }
        if (!editingName) {
            val labelText = if (activeTargetEnabled) {
                "Editing: ${activeTarget.label}"
            } else {
                "${activeTarget.label} (Off)"
            }
            partControlLabel.setText(labelText)
            partControlLabel.setColor((if (canEditTarget) UIScheme.primaryTextColor else UIScheme.disabledTextColor).toConstraint())
            partSyncCheckbox.isEnabled = canEditTarget
            partSyncCheckbox.state = activeTarget.key?.let { draft.parts?.get(it) } == null
        }
    }
}
