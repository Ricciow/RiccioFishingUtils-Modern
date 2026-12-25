package cloud.glitchdev.rfu.gui.components.cosmetics

import cloud.glitchdev.rfu.gui.UIScheme
import cloud.glitchdev.rfu.gui.components.checkbox.UICheckbox
import cloud.glitchdev.rfu.model.cosmetics.CosmeticPartFlags
import cloud.glitchdev.rfu.model.cosmetics.CosmeticPreset
import cloud.glitchdev.rfu.model.cosmetics.PlayerCosmeticSelection
import cloud.glitchdev.rfu.utils.gui.setHidden
import gg.essential.elementa.components.UIContainer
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

class UIPresetEditorPanel(
    private val onToggleFlag: (bit: Int, checked: Boolean) -> Unit,
    private val onOpenPrefixEmoji: () -> Unit,
    private val onClearPrefixEmoji: () -> Unit,
    private val onOpenSuffixEmoji: () -> Unit,
    private val onClearSuffixEmoji: () -> Unit
) : UIContainer() {
    companion object {
        private val FLAG_ROWS = listOf(
            ("Level" to CosmeticPartFlags.STYLE_LEVEL) to ("Level []" to CosmeticPartFlags.STYLE_LEVEL_BRACKETS),
            ("Rank" to CosmeticPartFlags.STYLE_RANK) to ("Rank +" to CosmeticPartFlags.STYLE_RANK_PLUS),
            ("Emblem" to CosmeticPartFlags.STYLE_EMBLEM) to ("Mentions" to CosmeticPartFlags.STYLE_MENTIONS)
        )
    }

    private val flagCheckboxes = LinkedHashMap<Int, UICheckbox>()
    private lateinit var badgeSection: UIContainer
    private lateinit var prefixEmojiSlot: UIEmojiSlot
    private lateinit var suffixEmojiSlot: UIEmojiSlot

    init {
        create()
    }

    private fun create() {
        UIText("Apply Style To").constrain {
            x = 0.pixels()
            y = 0.pixels()
            width = TextAspectConstraint()
            height = (9f * 0.85f).pixels()
            color = UIScheme.secondaryTextColor.toConstraint()
        } childOf this

        FLAG_ROWS.forEachIndexed { rowIdx, [left, right] ->
            val row = UIContainer().constrain {
                x = 0.pixels()
                y = SiblingConstraint(if (rowIdx == 0) 6f else 5f)
                width = 100.percent()
                height = 13.pixels()
            } childOf this

            val [leftLabel, leftBit] = left
            flagCheckboxes[leftBit] = UICheckbox(leftLabel, defaultState = false) { checked ->
                onToggleFlag(leftBit, checked)
            }.constrain {
                x = 0.percent()
                y = CenterConstraint()
                width = 50.percent()
                height = 100.percent()
            } childOf row

            val [rightLabel, rightBit] = right
            flagCheckboxes[rightBit] = UICheckbox(rightLabel, defaultState = false) { checked ->
                onToggleFlag(rightBit, checked)
            }.constrain {
                x = 50.percent()
                y = CenterConstraint()
                width = 50.percent()
                height = 100.percent()
            } childOf row
        }

        badgeSection = UIContainer().constrain {
            x = 0.pixels()
            y = SiblingConstraint(12f)
            width = 100.percent()
            height = 36.pixels()
        } childOf this

        UIText("Emoji").constrain {
            x = 0.pixels()
            y = 0.pixels()
            width = TextAspectConstraint()
            height = (9f * 0.85f).pixels()
            color = UIScheme.secondaryTextColor.toConstraint()
        } childOf badgeSection

        val emojisRow = UIContainer().constrain {
            x = 0.pixels()
            y = SiblingConstraint(5f)
            width = 100.percent()
            height = 18.pixels()
        } childOf badgeSection

        prefixEmojiSlot = UIEmojiSlot(
            label = "Before:",
            onClear = onClearPrefixEmoji,
            onOpen = onOpenPrefixEmoji
        ).constrain {
            x = 0.pixels()
            y = 0.pixels()
            width = 50.percent() - 3.pixels()
            height = 100.percent()
        } childOf emojisRow

        suffixEmojiSlot = UIEmojiSlot(
            label = "After:",
            onClear = onClearSuffixEmoji,
            onOpen = onOpenSuffixEmoji
        ).constrain {
            x = 0.pixels(alignOpposite = true)
            y = 0.pixels()
            width = 50.percent() - 3.pixels()
            height = 100.percent()
        } childOf emojisRow
    }

    fun sync(preset: CosmeticPreset?, draft: PlayerCosmeticSelection) {
        val presetAllowed = preset?.style?.flags?.and(CosmeticPartFlags.PRESET_ALLOWED_MASK) ?: 0
        for ((bit, checkbox) in flagCheckboxes) {
            val allowed = CosmeticPartFlags.has(presetAllowed, bit)
            checkbox.isEnabled = allowed
            checkbox.state = allowed && CosmeticPartFlags.has(draft.flags, bit)
        }

        val presetBadges = preset?.effectiveBadgeEmojiIds.orEmpty()
        badgeSection.setHidden(presetBadges.isEmpty())
        prefixEmojiSlot.setEmoji(preset?.resolveBadge(draft.prefixEmojiId, draft.presetPrefixBadge))
        suffixEmojiSlot.setEmoji(preset?.resolveBadge(draft.suffixEmojiId, draft.presetSuffixBadge))
    }
}
