package cloud.glitchdev.rfu.gui.components.partyfinder

import cloud.glitchdev.rfu.constants.text.TextEffects
import cloud.glitchdev.rfu.gui.UIScheme
import cloud.glitchdev.rfu.gui.components.elementa.UIVanillaTooltip
import cloud.glitchdev.rfu.model.data.DataOption
import cloud.glitchdev.rfu.utils.gui.UIImages
import gg.essential.elementa.components.UIContainer
import gg.essential.elementa.components.UIImage
import gg.essential.elementa.components.UIRoundedRectangle
import gg.essential.elementa.components.UIText
import gg.essential.elementa.constraints.AspectConstraint
import gg.essential.elementa.constraints.CenterConstraint
import gg.essential.elementa.constraints.ChildBasedMaxSizeConstraint
import gg.essential.elementa.constraints.ChildBasedSizeConstraint
import gg.essential.elementa.constraints.ColorConstraint
import gg.essential.elementa.constraints.HeightConstraint
import gg.essential.elementa.constraints.PositionConstraint
import gg.essential.elementa.constraints.ScaledTextConstraint
import gg.essential.elementa.constraints.SiblingConstraint
import gg.essential.elementa.constraints.TextAspectConstraint
import gg.essential.elementa.constraints.animation.Animations
import gg.essential.elementa.dsl.animate
import gg.essential.elementa.dsl.childOf
import gg.essential.elementa.dsl.constrain
import gg.essential.elementa.dsl.percent
import gg.essential.elementa.dsl.pixels
import gg.essential.elementa.dsl.plus
import gg.essential.elementa.dsl.times
import gg.essential.elementa.dsl.toConstraint
import gg.essential.universal.UKeyboard
import net.minecraft.network.chat.Component
import java.awt.Color

class UIToggleCard(
    val option: DataOption,
    initialState: Boolean = false,
    val allowExclude: Boolean = false,
    tooltipProvider: ((FilterState) -> List<Component>)? = null,
    var onStateChange: (FilterState) -> Unit = {},
    var onToggle: (Boolean) -> Unit = {}
) : UIRoundedRectangle(5f) {

    var tooltipProvider: ((FilterState) -> List<Component>)? = tooltipProvider
        set(value) {
            field = value
            if (::tooltipContainer.isInitialized) {
                tooltipContainer.tooltipEnabled = value != null
            }
        }

    var state: FilterState = if (initialState) FilterState.INCLUDE else FilterState.NEUTRAL
        set(value) {
            val coerced = if (!allowExclude && value == FilterState.EXCLUDE) FilterState.NEUTRAL else value
            if (field == coerced) return
            field = coerced
            updateState()
        }

    var selected: Boolean
        get() = state == FilterState.INCLUDE
        set(value) {
            state = if (value) FilterState.INCLUDE else FilterState.NEUTRAL
        }

    val excluded: Boolean
        get() = state == FilterState.EXCLUDE

    private val innerColor: ColorConstraint
        get() = when (state) {
            FilterState.NEUTRAL -> UIScheme.pfCardBg.toConstraint()
            FilterState.EXCLUDE -> UIScheme.pfConditionCardExclude.toConstraint()
            FilterState.INCLUDE -> when (option.value as? String) {
                "water" -> UIScheme.pfConditionCardWater
                "lava" -> UIScheme.pfConditionCardLava
                "hotspot" -> UIScheme.pfConditionCardHotspot
                "treasure" -> UIScheme.pfConditionCardTreasure
                "trophy" -> UIScheme.pfConditionCardTrophy
                "has_killer" -> UIScheme.pfConditionCardKiller
                "wither_impact" -> UIScheme.pfConditionCardWitherImpact
                "enderman_9" -> UIScheme.pfConditionCardEnderman9
                "brain_food" -> UIScheme.pfConditionCardBrainFood
                "bloodshot" -> UIScheme.pfConditionCardBloodshot
                "frozen_blaze" -> UIScheme.pfConditionCardFrozenBlaze
                "can_join" -> UIScheme.pfConditionCardCanJoin
                "location" -> UIScheme.getIslandColor(option.label)
                else -> UIScheme.pfConditionCardUnknown
            }.toConstraint()
        }

    private val borderColor: ColorConstraint
        get() = when (state) {
            FilterState.NEUTRAL -> UIScheme.pfCardBorder.toConstraint()
            FilterState.EXCLUDE -> UIScheme.pfConditionCardExcludeBorder.toConstraint()
            FilterState.INCLUDE -> when (option.value as? String) {
                "water" -> UIScheme.pfConditionCardWaterBorder
                "lava" -> UIScheme.pfConditionCardLavaBorder
                "hotspot" -> UIScheme.pfConditionCardHotspotBorder
                "treasure" -> UIScheme.pfConditionCardTreasureBorder
                "trophy" -> UIScheme.pfConditionCardTrophyBorder
                "has_killer" -> UIScheme.pfConditionCardKillerBorder
                "wither_impact" -> UIScheme.pfConditionCardWitherImpactBorder
                "enderman_9" -> UIScheme.pfConditionCardEnderman9Border
                "brain_food" -> UIScheme.pfConditionCardBrainFoodBorder
                "bloodshot" -> UIScheme.pfConditionCardBloodshotBorder
                "frozen_blaze" -> UIScheme.pfConditionCardFrozenBlazeBorder
                "can_join" -> UIScheme.pfConditionCardCanJoinBorder
                "location" -> UIScheme.getIslandBorderColor(option.label)
                else -> UIScheme.pfConditionCardUnknownBorder
            }.toConstraint()
        }

    private val textColor: ColorConstraint
        get() = when (state) {
            FilterState.NEUTRAL -> Color(100, 100, 100).toConstraint()
            FilterState.EXCLUDE -> UIScheme.pfConditionCardExcludeText.toConstraint()
            FilterState.INCLUDE -> borderColor
        }

    val textHeight: HeightConstraint = ScaledTextConstraint(0.7f)
    val icon: String
        get() {
            return when (option.value as? String) {
                "water" -> "/assets/rfu/ui/water.png"
                "lava" -> "/assets/rfu/ui/lava.png"
                "hotspot" -> "/assets/rfu/ui/location.png"
                "treasure" -> "/assets/rfu/ui/treasure.png"
                "trophy" -> "/assets/rfu/ui/trophy.png"
                "has_killer" -> "/assets/rfu/ui/has_killer.png"
                "wither_impact" -> "/assets/rfu/ui/wither_impact.png"
                "enderman_9" -> "/assets/rfu/ui/enderman_9.png"
                "brain_food" -> "/assets/rfu/ui/brain_food.png"
                "bloodshot" -> "/assets/rfu/ui/water.png"
                "frozen_blaze" -> "/assets/rfu/ui/frozen_blaze.png"
                "can_join" -> "/assets/rfu/ui/can_join.png"
                "location" -> "/assets/rfu/ui/location.png"
                "candy" -> "/assets/rfu/ui/candy.png"
                "unique" -> "/assets/rfu/ui/looting_5.png"
                else -> "/assets/rfu/ui/unknown.png"
            }
        }

    private val borderWidth: PositionConstraint = UIScheme.pfConditionCardWidth.pixels
    private val innerPadding: PositionConstraint = UIScheme.pfConditionCardPadding.pixels + 2.pixels

    private lateinit var tooltipContainer: UIVanillaTooltip
    private lateinit var background: UIRoundedRectangle
    private lateinit var innerContainer: UIContainer
    private lateinit var textUI: UIText
    private lateinit var iconUI: UIImage
    private var excludeIconUI: UIImage? = null

    init {
        create()
    }

    private fun formattedLabel(): String = if (state == FilterState.EXCLUDE) {
        "${TextEffects.STRIKE}${option.label.uppercase()}"
    } else {
        option.label.uppercase()
    }

    private fun create() {
        this.constrain {
            color = borderColor
            width = ChildBasedSizeConstraint() + borderWidth * 2
            height = ChildBasedMaxSizeConstraint() + borderWidth * 2
        }

        tooltipContainer = UIVanillaTooltip(tooltip = {
            tooltipProvider?.invoke(state).orEmpty()
        }).constrain {
            x = CenterConstraint()
            y = CenterConstraint()
            width = ChildBasedSizeConstraint()
            height = ChildBasedSizeConstraint()
        }.apply {
            tooltipEnabled = tooltipProvider != null
        } childOf this

        background = UIRoundedRectangle(5f).constrain {
            x = 0.pixels
            y = 0.pixels
            width = ChildBasedSizeConstraint() + innerPadding * 2
            height = ChildBasedMaxSizeConstraint() + innerPadding * 2
            color = innerColor
        } childOf tooltipContainer

        innerContainer = UIContainer().constrain {
            x = CenterConstraint()
            y = CenterConstraint()
            width = ChildBasedSizeConstraint()
            height = ChildBasedMaxSizeConstraint()
        } childOf background

        val iconContainer = UIContainer().constrain {
            x = SiblingConstraint()
            y = CenterConstraint()
            width = AspectConstraint(1f)
            height = 6.pixels
        } childOf innerContainer

        iconUI = UIImages.ofResource(icon).constrain {
            x = CenterConstraint()
            y = CenterConstraint()
            width = AspectConstraint()
            height = 100.percent
            color = textColor
        } childOf iconContainer

        if (allowExclude) {
            excludeIconUI = UIImages.ofResource("/assets/rfu/ui/block.png").constrain {
                x = CenterConstraint()
                y = CenterConstraint()
                width = AspectConstraint()
                height = 100.percent
                color = textColor
            } childOf iconContainer
            if (state == FilterState.EXCLUDE) {
                iconUI.hide(true)
            } else {
                excludeIconUI?.hide(true)
            }
        }

        textUI = UIText(formattedLabel()).constrain {
            x = SiblingConstraint(UIScheme.pfConditionCardPadding)
            y = CenterConstraint()
            width = TextAspectConstraint()
            height = textHeight
            color = textColor
        } childOf innerContainer

        this.onMouseClick { event ->
            val nextState = when {
                allowExclude && (event.mouseButton == 1 || (event.mouseButton == 0 && UKeyboard.isShiftKeyDown())) -> {
                    if (state == FilterState.EXCLUDE) FilterState.NEUTRAL else FilterState.EXCLUDE
                }
                event.mouseButton == 0 -> {
                    if (state == FilterState.INCLUDE) FilterState.NEUTRAL else FilterState.INCLUDE
                }
                else -> return@onMouseClick
            }
            state = nextState
            onStateChange(state)
            onToggle(selected)
        }

        this.onMouseEnter {
            if (state == FilterState.NEUTRAL) {
                this.animate {
                    setColorAnimation(Animations.OUT_QUAD, UIScheme.HOVER_EFFECT_DURATION, UIScheme.pfCardBorderHovered.toConstraint())
                }
            }
        }.onMouseLeave {
            if (state == FilterState.NEUTRAL) {
                this.animate {
                    setColorAnimation(Animations.OUT_QUAD, UIScheme.HOVER_EFFECT_DURATION, UIScheme.pfCardBorder.toConstraint())
                }
            }
        }
    }

    private fun updateState() {
        val duration = UIScheme.pfAnimationDuration
        val animType = Animations.OUT_QUAD
        val targetBorderColor = if (state == FilterState.NEUTRAL && isHovered()) {
            UIScheme.pfCardBorderHovered.toConstraint()
        } else {
            borderColor
        }

        textUI.setText(formattedLabel())

        if (allowExclude) {
            if (state == FilterState.EXCLUDE) {
                iconUI.hide(true)
                excludeIconUI?.unhide(true)
            } else {
                excludeIconUI?.hide(true)
                iconUI.unhide(true)
            }
        }

        this.animate {
            setColorAnimation(animType, duration, targetBorderColor)
        }
        background.animate {
            setColorAnimation(animType, duration, innerColor)
        }
        textUI.animate {
            setColorAnimation(animType, duration, textColor)
        }
        iconUI.animate {
            setColorAnimation(animType, duration, textColor)
        }
        excludeIconUI?.animate {
            setColorAnimation(animType, duration, textColor)
        }
    }
}
