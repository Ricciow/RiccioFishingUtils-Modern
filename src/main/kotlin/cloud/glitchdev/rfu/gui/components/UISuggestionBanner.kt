package cloud.glitchdev.rfu.gui.components

import cloud.glitchdev.rfu.gui.UIScheme
import cloud.glitchdev.rfu.utils.gui.UIImages
import cloud.glitchdev.rfu.utils.gui.isHidden
import gg.essential.elementa.UIComponent
import gg.essential.elementa.components.UIContainer
import gg.essential.elementa.components.UIImage
import gg.essential.elementa.components.UIRoundedRectangle
import gg.essential.elementa.components.UIText
import gg.essential.elementa.constraints.CenterConstraint
import gg.essential.elementa.constraints.ChildBasedMaxSizeConstraint
import gg.essential.elementa.constraints.ChildBasedSizeConstraint
import gg.essential.elementa.constraints.ColorConstraint
import gg.essential.elementa.constraints.ScaledTextConstraint
import gg.essential.elementa.constraints.SiblingConstraint
import gg.essential.elementa.constraints.TextAspectConstraint
import gg.essential.elementa.constraints.animation.Animations
import gg.essential.elementa.dsl.animate
import gg.essential.elementa.dsl.childOf
import gg.essential.elementa.dsl.constrain
import gg.essential.elementa.dsl.pixels
import gg.essential.elementa.dsl.plus
import gg.essential.elementa.dsl.toConstraint
import java.awt.Color

class UISuggestionBanner(
    text: String = "",
    private val iconResource: String? = null,
    private val dismissible: Boolean = true,
    private val radius: Float = 5f,
    private val textScale: Float = 0.78f,
    private val verticalOffset: Float = 4f,
    private val fadeInDuration: Float = 0.2f,
    var onClick: () -> Unit = {},
    var onDismiss: () -> Unit = {}
) : UIContainer(), Colorable {

    var borderColor: ColorConstraint = UIScheme.pfWindowSeparator.toConstraint()
    var primaryColor: ColorConstraint = UIScheme.pfSuggestionBg.toConstraint()
    var hoverColor: ColorConstraint = UIScheme.pfSuggestionBgHovered.toConstraint()
    var textColor: ColorConstraint = UIScheme.primaryTextColor.toConstraint()
    var iconColor: ColorConstraint = borderColor
    var dismissColor: ColorConstraint = UIScheme.secondaryTextColor.toConstraint()
    var dismissHoverColor: ColorConstraint = UIScheme.pfCardOverlayHoverColor.toConstraint()

    private val innerRadius = (radius - 1f).coerceAtLeast(0f)
    private var hovered = false
    private var dismissHovered = false
    private lateinit var bannerBox: UIRoundedRectangle
    private lateinit var innerBg: UIRoundedRectangle
    private lateinit var textComponent: UIText
    private var iconComponent: UIImage? = null
    private var dismissTextComponent: UIText? = null

    init {
        create(text)
    }

    private fun create(initialText: String) {
        constrain {
            width = ChildBasedMaxSizeConstraint()
            height = ChildBasedMaxSizeConstraint()
        }

        val anchor = UIContainer().constrain {
            x = CenterConstraint()
            y = 0.pixels()
            width = 0.pixels()
            height = 0.pixels()
        } childOf this

        bannerBox = UIRoundedRectangle(radius).constrain {
            x = CenterConstraint()
            y = verticalOffset.pixels(alignOpposite = true)
            width = ChildBasedSizeConstraint() + 2.pixels()
            height = ChildBasedSizeConstraint() + 2.pixels()
            color = borderColor
        } childOf anchor

        innerBg = UIRoundedRectangle(innerRadius).constrain {
            x = CenterConstraint()
            y = CenterConstraint()
            width = ChildBasedSizeConstraint() + 12.pixels()
            height = ChildBasedSizeConstraint() + 6.pixels()
            color = primaryColor
        } childOf bannerBox

        val content = UIContainer().constrain {
            x = CenterConstraint()
            y = CenterConstraint()
            width = ChildBasedSizeConstraint()
            height = ChildBasedMaxSizeConstraint()
        } childOf innerBg

        if (iconResource != null) {
            iconComponent = UIImages.ofResource(iconResource).constrain {
                x = SiblingConstraint()
                y = CenterConstraint()
                width = 7.pixels()
                height = 7.pixels()
                color = iconColor
            } childOf content
        }

        textComponent = UIText(initialText).constrain {
            x = SiblingConstraint(if (iconResource != null) 4f else 0f)
            y = CenterConstraint()
            width = TextAspectConstraint()
            height = ScaledTextConstraint(this@UISuggestionBanner.textScale)
            color = textColor
        } childOf content

        if (dismissible) {
            val dismissButton = UIContainer().constrain {
                x = SiblingConstraint(6f)
                y = CenterConstraint()
                width = 9.pixels()
                height = 9.pixels()
            } childOf content

            dismissTextComponent = UIText("×").constrain {
                x = CenterConstraint()
                y = CenterConstraint()
                width = TextAspectConstraint()
                height = ScaledTextConstraint(0.95f)
                color = dismissColor
            } childOf dismissButton

            dismissButton.onMouseEnter {
                dismissHovered = true
                dismissTextComponent?.animate {
                    setColorAnimation(Animations.OUT_QUAD, UIScheme.HOVER_EFFECT_DURATION, dismissHoverColor)
                }
            }.onMouseLeave {
                dismissHovered = false
                dismissTextComponent?.animate {
                    setColorAnimation(Animations.OUT_QUAD, UIScheme.HOVER_EFFECT_DURATION, dismissColor)
                }
            }.onMouseClick { event ->
                event.stopPropagation()
                onDismiss()
            }
        }

        bannerBox.onMouseEnter {
            hovered = true
            innerBg.animate {
                setColorAnimation(Animations.OUT_QUAD, UIScheme.HOVER_EFFECT_DURATION, hoverColor)
            }
        }.onMouseLeave {
            hovered = false
            innerBg.animate {
                setColorAnimation(Animations.OUT_QUAD, UIScheme.HOVER_EFFECT_DURATION, primaryColor)
            }
        }.onMouseClick { event ->
            event.stopPropagation()
            onClick()
        }

        bannerBox.hide(true)
    }

    fun setText(text: String) {
        if (::textComponent.isInitialized) {
            textComponent.setText(text)
        }
    }

    fun isBannerVisible(): Boolean = ::bannerBox.isInitialized && !bannerBox.isHidden()

    fun setVisible(visible: Boolean, floating: Boolean = true) {
        if (!::bannerBox.isInitialized) return
        if (visible) {
            bannerBox.isFloating = floating
            if (bannerBox.isHidden()) {
                bannerBox.constrain {
                    color = transparentOf(borderColor, bannerBox)
                    y = (verticalOffset - 2f).pixels(alignOpposite = true)
                }
                innerBg.constrain {
                    color = transparentOf(primaryColor, innerBg)
                }
                textComponent.constrain {
                    color = transparentOf(textColor, textComponent, minAlpha = 4)
                }
                iconComponent?.let { icon ->
                    icon.constrain { color = transparentOf(iconColor, icon) }
                }
                dismissTextComponent?.let { dismissText ->
                    dismissText.constrain { color = transparentOf(dismissColor, dismissText, minAlpha = 4) }
                }

                bannerBox.unhide(useLastPosition = true)

                bannerBox.animate {
                    setColorAnimation(Animations.OUT_QUAD, fadeInDuration, borderColor)
                    setYAnimation(Animations.OUT_QUAD, fadeInDuration, verticalOffset.pixels(alignOpposite = true))
                }
                innerBg.animate {
                    setColorAnimation(Animations.OUT_QUAD, fadeInDuration, primaryColor)
                }
                textComponent.animate {
                    setColorAnimation(Animations.OUT_QUAD, fadeInDuration, textColor)
                }
                iconComponent?.animate {
                    setColorAnimation(Animations.OUT_QUAD, fadeInDuration, iconColor)
                }
                dismissTextComponent?.animate {
                    setColorAnimation(Animations.OUT_QUAD, fadeInDuration, dismissColor)
                }
            }
        } else {
            hovered = false
            dismissHovered = false
            if (!bannerBox.isHidden()) bannerBox.hide(true)
            bannerBox.isFloating = false
        }
    }

    private fun transparentOf(constraint: ColorConstraint, component: UIComponent, minAlpha: Int = 0): ColorConstraint {
        val c = constraint.getColor(component)
        return Color(c.red, c.green, c.blue, minAlpha).toConstraint()
    }

    override fun refreshColors() {
        if (::bannerBox.isInitialized) {
            bannerBox.constrain { color = borderColor }
        }
        if (::innerBg.isInitialized) {
            innerBg.constrain { color = if (hovered) hoverColor else primaryColor }
        }
        if (::textComponent.isInitialized) {
            textComponent.constrain { color = textColor }
        }
        iconComponent?.constrain { color = iconColor }
        dismissTextComponent?.constrain { color = if (dismissHovered) dismissHoverColor else dismissColor }
    }
}
