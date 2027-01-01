package cloud.glitchdev.rfu.feature.other

import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.config.categories.OtherSettings
import cloud.glitchdev.rfu.data.mob.DeployableManager
import cloud.glitchdev.rfu.data.mob.DeployableType
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.chat.registerGameEvent
import cloud.glitchdev.rfu.events.managers.connection.registerDisconnectEvent
import cloud.glitchdev.rfu.events.managers.connection.registerJoinEvent
import cloud.glitchdev.rfu.feature.Feature
import cloud.glitchdev.rfu.feature.RFUFeature
import cloud.glitchdev.rfu.feature.fishing.FishingSession
import cloud.glitchdev.rfu.utils.Sounds
import cloud.glitchdev.rfu.utils.World
import cloud.glitchdev.rfu.utils.dsl.toUnformattedString

@RFUFeature
object LowManaAlert : Feature {
    //3,852/3,852
    private val MANA_REGEX = """([\d,]+)/([\d,]+)""".toRegex()
    private const val RETRIGGER_COOLDOWN_MS = 3_000L
    private const val REPEAT_INTERVAL_MS = 10_000L

    private var wasAlerting = false
    private var lastAlertTime = 0L

    override fun onInitialize(scope: EventScope) {
        resetState()
        scope.onClose { resetState() }
        scope.registerJoinEvent { resetState() }
        scope.registerDisconnectEvent { resetState() }
        scope.registerGameEvent(MANA_REGEX, isOverlay = true) { _, _, _, matches ->
            val settings = OtherSettings.lowMana
            if (!settings.enabled || !World.isInSkyblock) {
                resetState()
                return@registerGameEvent
            }

            if (settings.onlyWhenFishing && !(FishingSession.isFishing && !FishingSession.isPaused)) {
                wasAlerting = false
                return@registerGameEvent
            }

            if (settings.onlyWithoutFlareOrFlux && hasActiveFlareOrFlux()) {
                wasAlerting = false
                return@registerGameEvent
            }

            val match = matches ?: return@registerGameEvent
            val currentStr = match.groupValues[1]
            val maxStr = match.groupValues[2]
            val currentMana = currentStr.replace(",", "").toLongOrNull() ?: return@registerGameEvent
            val maxMana = maxStr.replace(",", "").toLongOrNull() ?: return@registerGameEvent
            if (maxMana <= 0L) return@registerGameEvent

            val percentage = (currentMana.toDouble() / maxMana.toDouble()) * 100.0
            if (percentage < settings.threshold) {
                val now = System.currentTimeMillis()
                val shouldTrigger = if (!wasAlerting) {
                    now - lastAlertTime >= RETRIGGER_COOLDOWN_MS
                } else {
                    now - lastAlertTime >= REPEAT_INTERVAL_MS
                }

                if (shouldTrigger) {
                    wasAlerting = true
                    lastAlertTime = now

                    settings.show(
                        "percent" to percentage.toInt(),
                        "current" to currentStr,
                        "max" to maxStr
                    )

                    if (settings.sound) {
                        Sounds.playSound("rfu:low_mana", 1f, settings.volume)
                    }
                }
            } else {
                wasAlerting = false
            }
        }
    }

    private fun hasActiveFlareOrFlux(): Boolean {
        val playerPos = mc.player?.position() ?: return false
        val flare = DeployableManager.getActiveDeployable(DeployableType.FLARE)
        if (flare != null && flare.isInRange(playerPos)) return true
        val flux = DeployableManager.getActiveDeployable(DeployableType.FLUX)
        if (flux != null && flux.isInRange(playerPos)) return true
        return false
    }

    private fun resetState() {
        wasAlerting = false
        lastAlertTime = 0L
    }
}
