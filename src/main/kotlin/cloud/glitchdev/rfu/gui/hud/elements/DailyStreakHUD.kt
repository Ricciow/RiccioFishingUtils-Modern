package cloud.glitchdev.rfu.gui.hud.elements

import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.config.categories.DailyStreakSettings
import cloud.glitchdev.rfu.constants.text.Emoji
import cloud.glitchdev.rfu.constants.text.TextColor.GOLD
import cloud.glitchdev.rfu.constants.text.TextColor.LIGHT_GREEN
import cloud.glitchdev.rfu.constants.text.TextColor.LIGHT_RED
import cloud.glitchdev.rfu.constants.text.TextColor.YELLOW
import cloud.glitchdev.rfu.constants.text.TextEffects.BOLD
import cloud.glitchdev.rfu.data.streak.DailyChallenge
import cloud.glitchdev.rfu.data.streak.DailyStreakManager
import cloud.glitchdev.rfu.events.managers.inventory.ArmorChangeEventManager
import cloud.glitchdev.rfu.events.managers.inventory.registerArmorChangeEvent
import cloud.glitchdev.rfu.events.managers.progress.registerStreakUpdatedEvent
import cloud.glitchdev.rfu.gui.UIScheme
import cloud.glitchdev.rfu.gui.components.elementa.BoundingBoxConstraint
import cloud.glitchdev.rfu.gui.components.elementa.UIEmoji
import cloud.glitchdev.rfu.gui.components.elementa.UIVanillaTooltip
import cloud.glitchdev.rfu.gui.hud.AbstractTextHudElement
import cloud.glitchdev.rfu.gui.hud.HudElement
import cloud.glitchdev.rfu.utils.dsl.compact
import cloud.glitchdev.rfu.utils.dsl.toReadableString
import cloud.glitchdev.rfu.utils.gui.UIImages
import gg.essential.elementa.components.UIContainer
import gg.essential.elementa.components.UIText
import gg.essential.elementa.constraints.CenterConstraint
import gg.essential.elementa.constraints.ChildBasedMaxSizeConstraint
import gg.essential.elementa.constraints.ScaledTextConstraint
import gg.essential.elementa.constraints.SiblingConstraint
import gg.essential.elementa.constraints.TextAspectConstraint
import gg.essential.elementa.constraints.animation.Animations
import gg.essential.elementa.dsl.animate
import gg.essential.elementa.dsl.childOf
import gg.essential.elementa.dsl.constrain
import gg.essential.elementa.dsl.percent
import gg.essential.elementa.dsl.pixels
import gg.essential.elementa.dsl.toConstraint
import net.minecraft.network.chat.Component
import java.awt.Color
import kotlin.time.toKotlinDuration

@HudElement
object DailyStreakHUD : AbstractTextHudElement("dailyStreakDisplay") {
    override val relatedSetting = "Daily Streaks"
    override val requirement: Boolean
        get() = DailyStreakSettings.dailyStreakEnabled

    override val isElementActive: Boolean
        get() {
            if (!DailyStreakSettings.dailyStreakEnabled) return false
            if (!DailyStreakSettings.dailyStreakHudEnabled) return false
            if (isEditing) return true
            if (!ArmorChangeEventManager.currentArmorSet.isWearingFishingArmor) return false
            if (DailyStreakSettings.autoHideCompletedHud) {
                return DailyStreakManager.data.todayChallenges.any { !it.isCompleted }
            }
            return true
        }

    override val renderOnInventory: Boolean = true

    override fun onInitialize(scope: EventScope) {
        super.onInitialize(scope)
        scope.registerStreakUpdatedEvent {
            updateState()
        }
        scope.registerArmorChangeEvent {
            updateState()
        }
    }

    override fun onUpdateState() {
        super.onUpdateState()

        text.clearLines()

        if (!enabled) return

        val data = DailyStreakManager.data

        val streakHeader = UIVanillaTooltip(tooltip = {
            val remaining = DailyStreakManager.getTimeUntilReset().toKotlinDuration().toReadableString()
            listOf(Component.literal("Resets in: $remaining"))
        }).constrain {
            width = BoundingBoxConstraint()
            height = ChildBasedMaxSizeConstraint()
        }
        UIEmoji(Emoji.icon("fire"), scale, includeSpacing = true) childOf streakHeader
        UIText("${GOLD}${BOLD}Daily Streak: ${YELLOW}${data.currentStreak} Days").constrain {
            x = SiblingConstraint()
            y = 0.pixels()
            width = ScaledTextConstraint(scale)
            height = TextAspectConstraint()
        } childOf streakHeader
        text.addLine(streakHeader)

        val canReroll = DailyStreakManager.canReroll()
        val showReroll = isOnInventory && canReroll

        if (data.todayChallenges.isEmpty()) {
            if (isEditing) {
                if (showReroll) {
                    val lineContainer = UIContainer()
                    UIText("${LIGHT_GREEN}✔ Daily Angler: 15/15m").constrain {
                        x = 0.pixels()
                        y = CenterConstraint()
                        width = ScaledTextConstraint(scale)
                        height = TextAspectConstraint()
                    } childOf lineContainer
                    createRerollButton(null, lineContainer)
                    text.addLine(lineContainer)
                } else {
                    text.addLine("${LIGHT_GREEN}✔ Daily Angler: 15/15m")
                }
            }
        } else {
            data.todayChallenges.forEach { challenge ->
                val icon = if (challenge.isCompleted) "${LIGHT_GREEN}✔" else "${LIGHT_RED}✘"
                val target = challenge.getTargetProgress()
                val targetStr = target.compact()
                val currentStr = challenge.currentProgress.compact()
                val progressStr = if (challenge.isCompleted) {
                    "${LIGHT_GREEN}$targetStr/$targetStr"
                } else {
                    "${YELLOW}$currentStr/$targetStr"
                }
                val lineText = "$icon ${GOLD}${challenge.getTitle()}: $progressStr"

                val lineContainer = UIVanillaTooltip(tooltip = {
                    challenge.getDescription().lines()
                        .filter { it.isNotBlank() }
                        .map { Component.literal(it) }
                }).constrain {
                    width = BoundingBoxConstraint()
                    height = ChildBasedMaxSizeConstraint()
                }
                UIText(lineText).constrain {
                    x = 0.pixels()
                    y = 0.pixels()
                    width = ScaledTextConstraint(scale)
                    height = TextAspectConstraint()
                } childOf lineContainer
                if (showReroll && !challenge.isCompleted) {
                    createRerollButton(challenge, lineContainer)
                }
                text.addLine(lineContainer)
            }
        }
    }

    private fun createRerollButton(challenge: DailyChallenge?, parent: UIContainer) {
        val iconSize = 7.5f * scale
        val rerollBtn = UIVanillaTooltip(Component.literal("Reroll")).constrain {
            x = SiblingConstraint(3f * scale)
            y = 0.pixels()
            width = iconSize.pixels()
            height = iconSize.pixels()
        } childOf parent

        val refreshImage = UIImages.ofResource("/assets/rfu/ui/refresh.png").constrain {
            x = CenterConstraint()
            y = CenterConstraint()
            width = 100.percent()
            height = 100.percent()
            color = Color(200, 200, 200).toConstraint()
        } childOf rerollBtn

        rerollBtn.onMouseEnter {
            if(isEditing) return@onMouseEnter
            refreshImage.animate {
                setColorAnimation(Animations.IN_EXP, UIScheme.HOVER_EFFECT_DURATION, Color(255, 255, 255).toConstraint())
            }
        }.onMouseLeave {
            if(isEditing) return@onMouseLeave
            refreshImage.animate {
                setColorAnimation(Animations.IN_EXP, UIScheme.HOVER_EFFECT_DURATION, Color(200, 200, 200).toConstraint())
            }
        }.onMouseClick { event ->
            if(isEditing) return@onMouseClick
            event.stopPropagation()
            if (challenge != null) {
                DailyStreakManager.rerollChallenge(challenge.id)
            }
        }
    }
}
