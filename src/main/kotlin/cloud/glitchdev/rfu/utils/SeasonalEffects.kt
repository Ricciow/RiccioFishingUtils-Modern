package cloud.glitchdev.rfu.utils

import cloud.glitchdev.rfu.config.categories.OtherSettings
import java.time.LocalDate
import java.time.Month

object SeasonalEffects {
    enum class Season {
        NONE,
        HALLOWEEN,
        CHRISTMAS
    }

    var debugOverride: Season? = null

    private val isHalloweenSeason: Boolean
        get() {
            val today = LocalDate.now()
            return (today.month == Month.OCTOBER && today.dayOfMonth >= 30) ||
                (today.month == Month.NOVEMBER && today.dayOfMonth == 1)
        }

    private val isChristmasSeason: Boolean
        get() {
            val today = LocalDate.now()
            return today.month == Month.DECEMBER && today.dayOfMonth in 20..26
        }

    val activeSeason: Season
        get() {
            debugOverride?.let { return it }
            if (!OtherSettings.seasonalEffects) return Season.NONE
            return when {
                isHalloweenSeason -> Season.HALLOWEEN
                isChristmasSeason -> Season.CHRISTMAS
                else -> Season.NONE
            }
        }

    val halloweenActive: Boolean
        get() = activeSeason == Season.HALLOWEEN

    val christmasActive: Boolean
        get() = activeSeason == Season.CHRISTMAS
}
