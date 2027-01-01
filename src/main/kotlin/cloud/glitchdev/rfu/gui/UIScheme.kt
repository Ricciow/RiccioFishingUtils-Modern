package cloud.glitchdev.rfu.gui

import cloud.glitchdev.rfu.constants.fishing.FishingIslands
import cloud.glitchdev.rfu.utils.SeasonalEffects
import java.awt.Color

object UIScheme {
    val primaryColor = Color(37, 114, 153)
    val primaryColorOpaque = primaryColor.increaseOpacity(127)

    val secondaryColor = Color(200, 200, 200)
    val secondaryColorOpaque = secondaryColor.increaseOpacity(127)

    val secondaryColorDisabled = Color(150, 150, 150)
    val secondaryColorDisabledOpaque = secondaryColorDisabled.increaseOpacity(127)

    val primaryTextColor = Color(255, 255, 255)
    val secondaryTextColor = Color(180, 180, 180)
    val placeholderTextColor = Color(150, 150, 150)

    val denyColor = Color(209, 23, 23)
    val allowColor = Color(23, 209, 51)

    val darkBackground = Color(0, 0, 0, 128)
    val transparent = Color(0, 0, 0, 0)

    val disabledColor = Color(60, 60, 60, 128)
    val disabledTextColor = Color(100, 100, 100)

    //Legacy Color
    val legacyAchievementTextColor = Color(90, 90, 90)

    //Boss Bar
    val barHighHP = Color(85, 255, 85)
    val barMediumHP = Color(255, 255, 85)
    val barLowHP = Color(255, 85, 85)
    val barShuriken = Color(85, 255, 255)

    //Died to jawbus
    val diedColor = Color(120, 7, 7)

    //Error Popup text
    val errorPopupColor = Color(255, 85, 85)

    //Achievements
    val trackedStarColor = Color(255, 215, 0)
    val untrackedStarColor = Color(160, 160, 160)
    val achievementIdColor = Color(100, 100, 100)
    val achievementDescriptionColor = Color(200, 200, 200)
    val achievementCompleteColor = Color(85, 255, 85)
    val achievementIncompleteColor = Color(255, 255, 85)
    val easyDifficultyColor = Color(85, 255, 85)
    val mediumDifficultyColor = Color(255, 255, 85)
    val hardDifficultyColor = Color(255, 85, 85)
    val veryHardDifficultyColor = Color(200, 40, 40)
    val impossibleDifficultyColor = Color(180, 0, 0)

    val postConfirmationColor = Color(23, 209, 51)
    
    //Sea Creatures Window
    val windowBackground = Color(30, 30, 30, 220)
    val sidebarBackground = Color(20, 20, 20, 180)
    val contentBackground = Color(40, 40, 40, 150)
    val selectedTextColor = Color.YELLOW

    //Emoji Window
    val emojiReplacementTextColor = Color(140, 140, 140)

    //Party Finder Window
    val pfWindowBackground = Color(30, 30, 30, 220)
    val pfWindowSeparator: Color = SeasonalColor(
        normal = Color(100, 128, 255),
        halloween = Color(160, 100, 230),
        christmas = Color(82, 227, 36)
    )
    val pfTitleText: Color = SeasonalColor(
        normal = Color(100, 128, 255),
        halloween = Color(160, 100, 230),
        christmas = Color(230, 72, 72)
    )
    val pfInputBg = Color(100, 100, 100, 200)
    val pfInputBgHovered: Color = SeasonalColor(
        normal = Color(45, 75, 200, 100),
        halloween = Color(115, 45, 200, 100),
        christmas = Color(28, 128, 48, 110)
    )
    val pfScrollBar = pfWindowSeparator
    val pfSpacing = 10f
    val pfSmallSpacing = 4f
    val pfFilterButtonSelected = pfWindowSeparator
    val pfFilterButtonSelectedBg = Color(70, 70, 70, 200)
    val pfDropdownSelected = pfWindowSeparator
    val pfDropdownOptionBg = Color(60, 60, 60)
    //Pf card
    val pfCardBg = pfWindowBackground
    val pfCardBorderWidth = 1.5f
    val pfCardInnerPadding = 5f
    val pfCardTinyPadding = 1f
    val pfCardSmallPadding = 3f
    val pfCardTitleScale = 1f
    val pfCardUserScale = 0.75f
    val pfCardDescriptionScale = 0.8f
    val pfCardBadgeSize = 20f
    val pfCardBadgeLabelScale = 0.5f
    val pfCardBadgeValueScale = 0.7f
    val pfCardOverflowLabelScale = 0.35f
    val pfCardOverflowValueScale = 0.65f
    val pfCardBorder = Color(100, 100, 100, 100)
    val pfCardBorderHovered: Color = SeasonalColor(
        normal = Color(45, 75, 200, 100),
        halloween = Color(115, 45, 200, 100),
        christmas = Color(28, 128, 48, 110)
    )
    val pfCardUserColor = Color(100, 100, 100)
    val pfCardTitleColor = Color.WHITE
    val pfCardTitleHoverColor = pfWindowSeparator
    val pfCardSeparator = Color(100, 100, 100)
    val pfCardSeparatorHover = pfWindowSeparator
    val pfCardLevelBorderColor = Color(100, 100, 100)
    val pfCardLevelBorderHoveredColor = pfWindowSeparator
    val pfCardLevelBgColor = pfWindowBackground
    val pfCardLevelLabelColor = Color(180, 180, 180)
    val pfCardDescriptionColor = Color(150, 150, 150)
    val pfCardOverlayHoverColor = Color(255, 85, 85)

    //Pf presets
    val pfCardPresetsDeleteTextHoverColor = Color(255, 85, 85)
    val pfCardPresetsDeleteHoverColor = Color(255, 85, 85, 128)
    //Pf Layout
    val pfInputHeight = 18f
    val pfDescriptionHeight = 30f
    val pfLabelScale = 0.6f
    val pfLabelSpacing = 2f
    val pfSectionSpacing = 10f
    val pfAnimationDuration = 0.25f
    //ConditionCard
    val pfConditionCardWidth = 1f
    val pfConditionCardPadding = 2f
    val pfConditionCardTextScale = 0.6f
    val pfConditionCardContentHeight = 9f * pfConditionCardTextScale
    val pfConditionCardWater = Color(42, 42, 128)
    val pfConditionCardWaterBorder = Color(85, 85, 255)
    val pfConditionCardLava = Color(128, 85, 0)
    val pfConditionCardLavaBorder = Color(255, 170, 0)
    val pfConditionCardHotspot = Color(128, 42, 85)
    val pfConditionCardHotspotBorder = Color(255, 105, 180)
    val pfSuggestionBg = Color(24, 24, 30, 248)
    val pfSuggestionBgHovered = Color(38, 38, 48, 252)
    val pfHotspotHintBg = Color(28, 22, 28, 248)
    val pfHotspotHintBgHovered = Color(54, 28, 44, 252)
    val pfTreasureHintBg = Color(30, 30, 20, 248)
    val pfTreasureHintBgHovered = Color(54, 54, 24, 252)
    val pfTrophyHintBg = Color(30, 26, 20, 248)
    val pfTrophyHintBgHovered = Color(56, 42, 22, 252)
    val pfConditionCardTreasure = Color(128, 128, 42)
    val pfConditionCardTreasureBorder = Color(255, 255, 85)
    val pfConditionCardTrophy = Color(128, 85, 30)
    val pfConditionCardTrophyBorder = Color(255, 190, 60)
    val pfConditionCardKiller = Color(128, 42, 42)
    val pfConditionCardKillerBorder = Color(255, 85, 85)
    val pfConditionCardEnderman9 = Color(85, 0, 85)
    val pfConditionCardEnderman9Border = Color(170, 0, 170)
    val pfConditionCardBrainFood = Color(128, 42, 128)
    val pfConditionCardBrainFoodBorder = Color(255, 85, 255)
    val pfConditionCardBloodshot = Color(100, 20, 20)
    val pfConditionCardBloodshotBorder = veryHardDifficultyColor
    val pfConditionCardWitherImpact = Color(55, 55, 55)
    val pfConditionCardWitherImpactBorder = Color(170, 170, 170)
    val pfConditionCardBobbinTime = Color(42, 85, 128)
    val pfConditionCardBobbinTimeBorder = Color(85, 170, 255)
    val pfConditionCardFrozenBlaze = Color(30, 105, 120)
    val pfConditionCardFrozenBlazeBorder = Color(85, 235, 255)
    val pfConditionCardCanJoin = Color(11, 104, 25)
    val pfConditionCardCanJoinBorder = Color(23, 209, 51)
    val pfConditionCardIsland = Color(45, 45, 45)
    val pfConditionCardIslandBorder = Color(100, 100, 100)
    val pfConditionCardExclude = Color(58, 22, 22)
    val pfConditionCardExcludeBorder = Color(220, 75, 75)
    val pfConditionCardExcludeText = Color(235, 110, 110)

    fun getIslandColor(island: String): Color {
        val islandObj = FishingIslands.findIslandObject(island)
        val baseColor = islandObj?.color ?: pfConditionCardIsland
        return Color(baseColor.red / 3, baseColor.green / 3, baseColor.blue / 3)
    }

    fun getIslandBorderColor(island: String): Color {
        val islandObj = FishingIslands.findIslandObject(island)
        return islandObj?.color ?: pfConditionCardIslandBorder
    }

    val pfConditionCardUnknown = Color(100, 100, 100)
    val pfConditionCardUnknownBorder = Color(200, 200, 200)

    //Cosmetics Window
    val cosmeticsCardBg = pfCardBg
    val cosmeticsCardHoverBg = pfInputBgHovered
    val cosmeticsActiveBg = pfFilterButtonSelectedBg
    val cosmeticsActiveHoverBg = pfInputBg
    val cosmeticsApplyColor = Color(34, 168, 88, 220)
    val cosmeticsApplyHoverColor = Color(44, 198, 104, 235)
    val cosmeticsApplyDisabledColor = disabledColor
    val cosmeticsIconDisabledBg = disabledColor
    val cosmeticsIconDisabledText = pfCardDescriptionColor
    val cosmeticsSlotBorderIdle = pfCardBorder
    val cosmeticsSlotBorderDisabled = disabledColor
    val cosmeticsPreviewBorder = pfCardBorder
    val cosmeticsPreviewBg = Color(22, 22, 22, 242)
    val cosmeticsChatMessageColor = Color(240, 240, 240)
    val cosmeticsSliderTrackBg = pfFilterButtonSelectedBg
    val cosmeticsSliderTrackDisabled = disabledColor
    val cosmeticsPickerFrameBorder = pfCardBorder
    val cosmeticsPickerSwatchBorder = pfCardLevelBorderColor
    val cosmeticsPickerCursorInner = Color(20, 20, 20)
    val cosmeticsPickerCursorInnerDisabled = Color(42, 42, 42)
    val cosmeticsPickerDarkEndDisabled = Color(30, 30, 30)
    val cosmeticsPickerInputBg = pfFilterButtonSelectedBg
    val cosmeticsPickerInputHoverBg = pfInputBgHovered
    val cosmeticsEmojiOverlayBg = pfWindowBackground
    val cosmeticsEmojiTileBg = pfCardBg
    val cosmeticsEmojiTileHoverBg = pfInputBgHovered
    val cosmeticsEmojiTileSelectedBg = pfFilterButtonSelectedBg
    val cosmeticsLockedEmojiTint = Color(160, 160, 160)
    val cosmeticsEmojiInputBg = pfFilterButtonSelectedBg
    val cosmeticsEmojiInputHoverBg = pfInputBgHovered
    val cosmeticsEmojiButtonBg = pfCardBg
    val cosmeticsEmojiButtonHoverBg = pfInputBgHovered
    val cosmeticsLockOverlayBg = Color(8, 10, 16, 178)
    val cosmeticsLockIconTint = Color(235, 238, 245, 235)

    private class SeasonalColor(
        normal: Color,
        private val halloween: Color = normal,
        private val christmas: Color = normal
    ) : Color(normal.rgb, true) {
        override fun getRGB(): Int = when (SeasonalEffects.activeSeason) {
            SeasonalEffects.Season.HALLOWEEN -> halloween.rgb
            SeasonalEffects.Season.CHRISTMAS -> christmas.rgb
            SeasonalEffects.Season.NONE -> super.getRGB()
        }

        override fun equals(other: Any?): Boolean = other is Color && rgb == other.rgb

        override fun hashCode(): Int = rgb
    }

    const val HOVER_EFFECT_DURATION = 0.1f

    fun Color.increaseOpacity(amount: Int): Color {
        return Color(red, green, blue, maxOf(alpha - amount, 0))
    }
    
    fun Color.decreaseOpacity(amount: Int): Color {
        return Color(red, green, blue, minOf(alpha + amount, 255))
    }
}
