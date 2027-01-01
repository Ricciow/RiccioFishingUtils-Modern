package cloud.glitchdev.rfu.gui.components.cosmetics

import cloud.glitchdev.rfu.data.other.SavedCosmeticStyles
import cloud.glitchdev.rfu.gui.UIScheme
import cloud.glitchdev.rfu.gui.components.UIButton
import cloud.glitchdev.rfu.gui.components.UIPopup
import cloud.glitchdev.rfu.gui.components.colors
import cloud.glitchdev.rfu.gui.components.elementa.FillConstraint
import cloud.glitchdev.rfu.gui.components.elementa.TextWrappingConstraint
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
import gg.essential.elementa.components.UIWrappedText
import gg.essential.elementa.constraints.AspectConstraint
import gg.essential.elementa.constraints.CenterConstraint
import gg.essential.elementa.constraints.ChildBasedSizeConstraint
import gg.essential.elementa.constraints.ScaledTextConstraint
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
import gg.essential.elementa.effects.ScissorEffect
import java.awt.Color

internal class UISavedStylesModal(
    private val currentDraft: () -> PlayerCosmeticSelection,
    private val previewStyle: (PlayerCosmeticSelection) -> NameStyle?,
    private val onLoad: (PlayerCosmeticSelection) -> Unit
) : UIBlock(Color(0, 0, 0, 127)) {
    private val borderWidth = UIScheme.pfCardBorderWidth
    private val foreground = VanillaForegroundEffect()

    private lateinit var draftPreview: UINamePreview
    private lateinit var savedSectionLabel: UIText
    private lateinit var emptyNotice: UIWrappedText
    private lateinit var styleList: ScrollComponent
    private lateinit var popup: UIPopup

    init {
        create()
    }

    private fun create() {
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

        val modalContainer = UIRoundedRectangle(5f).constrain {
            x = CenterConstraint()
            y = CenterConstraint()
            width = min(90.percent(), 380.pixels())
            height = min(85.percent(), 240.pixels())
            color = UIScheme.pfCardBorder.toConstraint()
        } childOf this

        val innerBg = UIRoundedRectangle(5f).constrain {
            x = CenterConstraint()
            y = CenterConstraint()
            width = 100.percent() - (borderWidth * 2).pixels()
            height = 100.percent() - (borderWidth * 2).pixels()
            color = UIScheme.pfCardBg.toConstraint()
        } childOf modalContainer effect ScissorEffect()

        val content = UIContainer().constrain {
            x = CenterConstraint()
            y = CenterConstraint()
            width = 100.percent() - 20.pixels()
            height = 100.percent() - 20.pixels()
        } childOf innerBg

        createHeader(content)
        createSaveSection(content)
        createSeparator(content)
        createListSection(content)

        popup = UIPopup(5f, "", isBordered = true).colors {
            primaryColor = UIScheme.pfCardBorder.toConstraint()
            innerColor = UIScheme.pfCardBg.toConstraint()
            buttonPrimaryColor = UIScheme.pfInputBg.toConstraint()
            buttonHoverColor = UIScheme.pfCardBorderHovered.toConstraint()
            buttonHoverTextColor = UIScheme.pfCardTitleHoverColor.toConstraint()
        }.apply { isFloating = false } childOf this
        popup.setHidden(true)
    }

    private fun createHeader(parent: UIContainer) {
        val header = UIContainer().constrain {
            x = 0.pixels()
            y = 0.pixels()
            width = 100.percent()
            height = 20.pixels()
        } childOf parent

        UIText("Saved Styles").constrain {
            x = 0.pixels()
            y = CenterConstraint()
            width = TextAspectConstraint()
            height = (9f * 1.25f).pixels()
            color = UIScheme.pfTitleText.toConstraint()
        } childOf header

        UIButton("X", radiusProps = 4f, onClick = ::close).constrain {
            x = 0.pixels(alignOpposite = true)
            y = CenterConstraint()
            width = AspectConstraint(1f)
            height = 16.pixels()
        }.colors {
            primaryColor = UIScheme.pfInputBg.toConstraint()
            hoverColor = UIScheme.pfCardOverlayHoverColor.toConstraint()
            textColor = UIScheme.primaryTextColor.toConstraint()
            hoverTextColor = UIScheme.primaryTextColor.toConstraint()
        } childOf header
    }

    private fun createSaveSection(parent: UIContainer) {
        val saveSection = UIContainer().constrain {
            x = 0.pixels()
            y = SiblingConstraint(8f)
            width = 100.percent()
            height = ChildBasedSizeConstraint()
        } childOf parent

        createLabel("CURRENT STYLE", saveSection, 0f)

        val saveRow = UIContainer().constrain {
            x = 0.pixels()
            y = SiblingConstraint(4f)
            width = 100.percent()
            height = 24.pixels()
        } childOf saveSection

        draftPreview = UINamePreview(showPlayerModel = false).constrain {
            x = 0.pixels()
            y = CenterConstraint()
            width = max(0.pixels(), 100.percent() - 78.pixels())
            height = 100.percent()
        } childOf saveRow

        UIButton("Save Style", radiusProps = 4f, baseTextScale = 0.85f, onClick = ::saveStyle).constrain {
            x = 0.pixels(alignOpposite = true)
            y = CenterConstraint()
            width = 70.pixels()
            height = 100.percent()
        }.colors {
            primaryColor = UIScheme.pfInputBg.toConstraint()
            hoverColor = UIScheme.pfCardBorderHovered.toConstraint()
            textColor = UIScheme.primaryTextColor.toConstraint()
            hoverTextColor = UIScheme.pfCardTitleHoverColor.toConstraint()
        } childOf saveRow
    }

    private fun createSeparator(parent: UIContainer) {
        UIRoundedRectangle(1f).constrain {
            x = CenterConstraint()
            y = SiblingConstraint(10f)
            width = 100.percent()
            height = 1.pixels()
            color = UIScheme.pfWindowSeparator.toConstraint()
        } childOf parent
    }

    private fun createListSection(parent: UIContainer) {
        val listSection = UIContainer().constrain {
            x = 0.pixels()
            y = SiblingConstraint(8f)
            width = 100.percent()
            height = FillConstraint()
        } childOf parent

        savedSectionLabel = createLabel("SAVED STYLES", listSection, 0f)

        val listContainer = UIContainer().constrain {
            x = 0.pixels()
            y = SiblingConstraint(5f)
            width = 100.percent()
            height = FillConstraint()
        } childOf listSection

        styleList = ScrollComponent(verticalScrollEnabled = true).constrain {
            x = 0.pixels()
            y = 0.pixels()
            width = 100.percent() - 7.pixels()
            height = 100.percent()
        } childOf listContainer

        val scrollbar = UIRoundedRectangle(1.5f).constrain {
            x = 0.pixels(alignOpposite = true)
            width = 3.pixels()
            height = 100.percent()
            color = UIScheme.pfScrollBar.toConstraint()
        } childOf listContainer
        styleList.setVerticalScrollBarComponent(scrollbar, hideWhenUseless = true)

        emptyNotice = UIWrappedText("No saved styles yet.\nSave your current style above!", centered = true).constrain {
            x = CenterConstraint()
            y = CenterConstraint()
            width = 100.percent()
            height = TextWrappingConstraint()
            color = UIScheme.placeholderTextColor.toConstraint()
        } childOf listContainer
    }

    private fun createLabel(text: String, parent: UIContainer, topPadding: Float): UIText =
        UIText(text).constrain {
            x = 0.pixels()
            y = SiblingConstraint(topPadding)
            width = TextAspectConstraint()
            height = ScaledTextConstraint(UIScheme.pfLabelScale)
            color = UIScheme.pfCardUserColor.toConstraint()
        } childOf parent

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
        savedSectionLabel.setText(if (styles.isEmpty()) "SAVED STYLES" else "SAVED STYLES (${styles.size})")
        emptyNotice.setHidden(styles.isNotEmpty())
        styles.entries.toList().asReversed().forEachIndexed { index, (id, selection) ->
            createStyleRow(id, selection, isFirst = index == 0)
        }
    }

    private fun createStyleRow(id: String, selection: PlayerCosmeticSelection, isFirst: Boolean) {
        val card = UIRoundedRectangle(4f).constrain {
            x = 0.pixels()
            y = if (isFirst) 0.pixels() else SiblingConstraint(6f)
            width = 100.percent()
            height = 30.pixels()
            color = UIScheme.pfCardBorder.toConstraint()
        } childOf styleList

        UINamePreview(showPlayerModel = false).apply {
            setStyle(previewStyle(selection))
        }.constrain {
            x = 5.pixels()
            y = CenterConstraint()
            width = max(0.pixels(), 100.percent() - 110.pixels())
            height = 22.pixels()
        } childOf card

        UIButton("Load", radiusProps = 4f, baseTextScale = 0.85f) {
            close()
            onLoad(selection)
        }.constrain {
            x = 54.pixels(alignOpposite = true)
            y = CenterConstraint()
            width = 43.pixels()
            height = 18.pixels()
        }.colors {
            primaryColor = UIScheme.pfInputBg.toConstraint()
            hoverColor = UIScheme.pfCardBorderHovered.toConstraint()
            textColor = UIScheme.primaryTextColor.toConstraint()
            hoverTextColor = UIScheme.pfCardTitleHoverColor.toConstraint()
        } childOf card

        UIButton("Delete", radiusProps = 4f, baseTextScale = 0.85f) {
            popup.showWarning("Delete this saved style?", confirmText = "Delete") {
                SavedCosmeticStyles.delete(id)
                refreshList()
            }
        }.constrain {
            x = 5.pixels(alignOpposite = true)
            y = CenterConstraint()
            width = 43.pixels()
            height = 18.pixels()
        }.colors {
            primaryColor = UIScheme.pfInputBg.toConstraint()
            hoverColor = UIScheme.pfCardPresetsDeleteHoverColor.toConstraint()
            textColor = UIScheme.primaryTextColor.toConstraint()
            hoverTextColor = UIScheme.pfCardPresetsDeleteTextHoverColor.toConstraint()
        } childOf card
    }
}
