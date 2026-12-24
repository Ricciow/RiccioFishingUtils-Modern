package cloud.glitchdev.rfu.gui.components.cosmetics

import cloud.glitchdev.rfu.data.other.SavedCosmeticStyles
import cloud.glitchdev.rfu.gui.UIScheme
import cloud.glitchdev.rfu.gui.components.UIButton
import cloud.glitchdev.rfu.gui.components.UIPopup
import cloud.glitchdev.rfu.gui.components.colors
import cloud.glitchdev.rfu.gui.components.elementa.VanillaForegroundEffect
import cloud.glitchdev.rfu.model.cosmetics.NameStyle
import cloud.glitchdev.rfu.model.cosmetics.PlayerCosmeticSelection
import cloud.glitchdev.rfu.utils.gui.isHidden
import cloud.glitchdev.rfu.utils.gui.setHidden
import gg.essential.elementa.components.ScrollComponent
import gg.essential.elementa.components.UIBlock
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
import gg.essential.elementa.dsl.min
import gg.essential.elementa.dsl.minus
import gg.essential.elementa.dsl.percent
import gg.essential.elementa.dsl.pixels
import gg.essential.elementa.dsl.toConstraint
import java.awt.Color

internal class UISavedStylesModal(
    private val currentDraft: () -> PlayerCosmeticSelection,
    private val previewStyle: (PlayerCosmeticSelection) -> NameStyle?,
    private val onLoad: (PlayerCosmeticSelection) -> Unit
) : UIBlock(Color(0, 0, 0, 127)) {
    private val draftPreview: UINamePreview
    private val styleList: ScrollComponent
    private val popup: UIPopup
    private val foreground = VanillaForegroundEffect()

    init {
        constrain {
            x = 0.pixels()
            y = 0.pixels()
            width = 100.percent()
            height = 100.percent()
            isFloating = true
        }
        this effect foreground
        onMouseClick { it.stopPropagation() }
        onMouseScroll { it.stopPropagation() }

        val panel = UIRoundedRectangle(5f).constrain {
            x = CenterConstraint()
            y = CenterConstraint()
            width = min(90.percent(), 360.pixels())
            height = min(85.percent(), 210.pixels())
            color = UIScheme.pfWindowBackground.toConstraint()
        } childOf this

        val content = UIContainer().constrain {
            x = CenterConstraint()
            y = CenterConstraint()
            width = 100.percent() - 14.pixels()
            height = 100.percent() - 14.pixels()
        } childOf panel

        val header = UIContainer().constrain {
            width = 100.percent()
            height = 18.pixels()
        } childOf content

        UIText("Saved Styles").constrain {
            y = CenterConstraint()
            width = TextAspectConstraint()
            height = 10.pixels()
            color = UIScheme.pfTitleText.toConstraint()
        } childOf header

        actionButton("Close", ::close).constrain {
            x = 0.pixels(alignOpposite = true)
            width = 42.pixels()
            height = 100.percent()
        } childOf header

        val saveRow = UIContainer().constrain {
            y = SiblingConstraint(5f)
            width = 100.percent()
            height = 24.pixels()
        } childOf content

        draftPreview = UINamePreview(showPlayerModel = false).constrain {
            width = max(0.pixels(), 100.percent() - 71.pixels())
            height = 100.percent()
        } childOf saveRow

        actionButton("Save Style", ::saveStyle).constrain {
            x = 0.pixels(alignOpposite = true)
            width = 66.pixels()
            height = 100.percent()
        } childOf saveRow

        val listArea = UIContainer().constrain {
            y = SiblingConstraint(7f)
            width = 100.percent()
            height = max(0.pixels(), FillConstraint())
        } childOf content

        styleList = ScrollComponent(verticalScrollEnabled = true).constrain {
            width = 100.percent() - 5.pixels()
            height = 100.percent()
        } childOf listArea

        val scrollbar = UIRoundedRectangle(1.5f).constrain {
            x = 0.pixels(alignOpposite = true)
            width = 3.pixels()
            height = 100.percent()
            color = UIScheme.pfScrollBar.toConstraint()
        } childOf listArea
        styleList.setVerticalScrollBarComponent(scrollbar, hideWhenUseless = true)

        popup = UIPopup(5f, "", isBordered = true).colors {
            primaryColor = UIScheme.pfCardBorder.toConstraint()
            innerColor = UIScheme.pfCardBg.toConstraint()
            buttonPrimaryColor = UIScheme.pfCardBorder.toConstraint()
            buttonHoverColor = UIScheme.pfCardBorderHovered.toConstraint()
        }.apply { isFloating = false } childOf this
        popup.setHidden(true)
    }

    fun open() {
        setHidden(false)
        draftPreview.refreshPlayerContext()
        refreshDraftPreview()
        refreshList()
        styleList.scrollToTop(smoothScroll = false)
    }

    fun close() {
        popup.setHidden(true)
        popup.onConfirm = null
        setHidden(true)
    }

    fun releaseRenderResources() = foreground.close()

    fun refreshDraftPreview() {
        if (!isHidden()) draftPreview.setStyle(previewStyle(currentDraft()))
    }

    private fun saveStyle() {
        SavedCosmeticStyles.save(currentDraft())
        refreshList()
        styleList.scrollToTop(smoothScroll = false)
    }

    private fun refreshList() {
        styleList.clearChildren()
        val styles = SavedCosmeticStyles.styles
        if (styles.isEmpty()) {
            UIText("No saved styles yet.").constrain {
                x = 2.pixels()
                y = 3.pixels()
                width = TextAspectConstraint()
                height = 8.pixels()
                color = UIScheme.secondaryTextColor.toConstraint()
            } childOf styleList
        }
        for ((id, selection) in styles.entries.toList().asReversed()) {
            createStyleRow(id, selection)
        }
    }

    private fun createStyleRow(id: String, selection: PlayerCosmeticSelection) {
        val row = UIRoundedRectangle(3f).constrain {
            y = SiblingConstraint(3f)
            width = 100.percent()
            height = 24.pixels()
            color = UIScheme.cosmeticsCardBg.toConstraint()
        } childOf styleList

        UINamePreview(showPlayerModel = false).apply {
            setStyle(previewStyle(selection))
        }.constrain {
            x = 2.pixels()
            y = CenterConstraint()
            width = max(0.pixels(), 100.percent() - 96.pixels())
            height = 100.percent() - 4.pixels()
        } childOf row

        actionButton("Load") {
            close()
            onLoad(selection)
        }.constrain {
            x = 49.pixels(alignOpposite = true)
            y = CenterConstraint()
            width = 42.pixels()
            height = 16.pixels()
        } childOf row

        actionButton("Delete") {
            popup.showWarning("Delete this saved style?", confirmText = "Delete") {
                SavedCosmeticStyles.delete(id)
                refreshList()
            }
        }.constrain {
            x = 3.pixels(alignOpposite = true)
            y = CenterConstraint()
            width = 42.pixels()
            height = 16.pixels()
        } childOf row
    }

    private fun actionButton(text: String, onClick: () -> Unit) =
        UIButton(text, radiusProps = 3f, baseTextScale = 0.85f, onClick = onClick).colors {
            primaryColor = UIScheme.cosmeticsEmojiButtonBg.toConstraint()
            hoverColor = UIScheme.cosmeticsEmojiButtonHoverBg.toConstraint()
            disabledColor = UIScheme.cosmeticsApplyDisabledColor.toConstraint()
            secondaryTextColor = UIScheme.disabledTextColor.toConstraint()
        }
}
