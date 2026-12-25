package cloud.glitchdev.rfu.gui.components.cosmetics

import cloud.glitchdev.rfu.gui.UIScheme
import cloud.glitchdev.rfu.gui.components.elementa.UIEmoji
import cloud.glitchdev.rfu.model.cosmetics.CosmeticEmojis
import gg.essential.elementa.components.UIContainer
import gg.essential.elementa.components.UIRoundedRectangle
import gg.essential.elementa.components.UIText
import gg.essential.elementa.constraints.CenterConstraint
import gg.essential.elementa.constraints.FillConstraint
import gg.essential.elementa.constraints.SiblingConstraint
import gg.essential.elementa.constraints.TextAspectConstraint
import gg.essential.elementa.dsl.childOf
import gg.essential.elementa.dsl.constrain
import gg.essential.elementa.dsl.effect
import gg.essential.elementa.dsl.max
import gg.essential.elementa.dsl.minus
import gg.essential.elementa.dsl.percent
import gg.essential.elementa.dsl.pixels
import gg.essential.elementa.dsl.toConstraint
import gg.essential.elementa.effects.ScissorEffect
import java.awt.Color

class UIEmojiSlot(
    private val label: String,
    private val onClear: () -> Unit,
    private val onOpen: () -> Unit
) : UIRoundedRectangle(3f) {
    private lateinit var content: UIContainer
    private var renderedEmojiId: String? = ""

    init {
        create()
    }

    private fun create() {
        constrain {
            color = UIScheme.cosmeticsCardBg.toConstraint()
        }.apply {
            onMouseEnter {
                setColor(UIScheme.cosmeticsCardHoverBg.toConstraint())
            }
            onMouseLeave {
                setColor(UIScheme.cosmeticsCardBg.toConstraint())
            }
            onMouseClick { event ->
                event.stopPropagation()
                if (event.mouseButton == 1) {
                    onClear()
                } else {
                    onOpen()
                }
            }
        } effect ScissorEffect()

        UIText(label).constrain {
            x = 5.pixels()
            y = CenterConstraint()
            width = TextAspectConstraint()
            height = (9f * 0.78f).pixels()
            color = UIScheme.secondaryTextColor.toConstraint()
        } childOf this

        content = UIContainer().constrain {
            x = SiblingConstraint(4f)
            y = CenterConstraint()
            width = max(10.pixels(), FillConstraint() - 4.pixels())
            height = 100.percent()
        } childOf this
    }

    fun setEmoji(emojiId: String?) {
        if (emojiId == renderedEmojiId) return
        renderedEmojiId = emojiId
        content.clearChildren()
        val emoji = CosmeticEmojis.findById(emojiId)
        if (emoji == null) {
            UIText("None").constrain {
                x = 0.pixels()
                y = CenterConstraint()
                width = TextAspectConstraint()
                height = (9f * 0.78f).pixels()
                color = UIScheme.cosmeticsIconDisabledText.toConstraint()
            } childOf content
            return
        }

        if (emoji.font != null) {
            UIEmoji(emoji, 1.0f).constrain {
                x = 0.pixels()
                y = CenterConstraint()
                color = Color.WHITE.toConstraint()
            } childOf content
        } else {
            UIText(emoji.text).constrain {
                x = 0.pixels()
                y = CenterConstraint()
                width = TextAspectConstraint()
                height = (9f * 0.85f).pixels()
                color = Color.WHITE.toConstraint()
            } childOf content
        }

        UIText(emoji.displayName).constrain {
            x = SiblingConstraint(4f)
            y = CenterConstraint()
            width = TextAspectConstraint()
            height = (9f * 0.78f).pixels()
            color = UIScheme.primaryTextColor.toConstraint()
        } childOf content
    }
}
