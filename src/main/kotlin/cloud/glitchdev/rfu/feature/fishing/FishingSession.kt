package cloud.glitchdev.rfu.feature.fishing

import cloud.glitchdev.rfu.events.managers.fishing.FishingSessionEndEventManager
import cloud.glitchdev.rfu.events.managers.fishing.FishingSessionPauseEventManager
import cloud.glitchdev.rfu.events.managers.fishing.FishingSessionResumeEventManager
import cloud.glitchdev.rfu.events.managers.fishing.FishingSessionStartEventManager
import cloud.glitchdev.rfu.events.managers.fishing.FishingSessionUpdatedEventManager
import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.config.categories.GeneralFishing
import cloud.glitchdev.rfu.constants.text.TextColor
import cloud.glitchdev.rfu.constants.text.TextStyle
import cloud.glitchdev.rfu.data.fishing.Hotspot
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.inventory.registerArmorChangeEvent
import cloud.glitchdev.rfu.events.managers.connection.registerLocationEvent
import cloud.glitchdev.rfu.events.managers.inventory.registerItemUsedEvent
import cloud.glitchdev.rfu.events.managers.input.registerKeybind
import cloud.glitchdev.rfu.events.managers.fishing.registerSeaCreatureCatchEvent
import cloud.glitchdev.rfu.events.managers.fishing.registerTreasureCatchEvent
import cloud.glitchdev.rfu.events.managers.lifecycle.registerTickEvent
import cloud.glitchdev.rfu.events.managers.player.PetUpdateEventManager
import cloud.glitchdev.rfu.events.managers.player.registerPetUpdateEvent
import cloud.glitchdev.rfu.events.managers.progress.registerSkillXpUpdateEvent
import cloud.glitchdev.rfu.utils.SkillTracker
import cloud.glitchdev.rfu.constants.skyblock.SkillType
import cloud.glitchdev.rfu.feature.Feature
import cloud.glitchdev.rfu.feature.RFUFeature
import cloud.glitchdev.rfu.feature.ink.InkSessionTracker
import cloud.glitchdev.rfu.utils.SlidingRateTracker
import cloud.glitchdev.rfu.utils.TextUtils
import cloud.glitchdev.rfu.utils.command.Command
import cloud.glitchdev.rfu.utils.command.SimpleCommand
import cloud.glitchdev.rfu.utils.dsl.isFishingRod
import cloud.glitchdev.rfu.utils.dsl.isWearingTrophyHunterArmor
import com.mojang.brigadier.context.CommandContext
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource
import net.minecraft.core.component.DataComponents
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

@RFUFeature
object FishingSession : Feature {

    enum class FishingType {
        NORMAL,
        TROPHY,
        TREASURE
    }

    val xpTracker = SlidingRateTracker()
    val scTracker = SlidingRateTracker()
    val inkTracker = SlidingRateTracker()
    var lastHotspot : Hotspot? = null

    val isHotspotFishing : Boolean
        get() = lastHotspot != null && fishingType == FishingType.NORMAL

    var fishingType: FishingType = FishingType.NORMAL
        private set

    val isTrophyFishing: Boolean
        get() = fishingType == FishingType.TROPHY

    private val isPrecursorDroneActive: Boolean
        get() = PetUpdateEventManager.currentPetName?.removeSuffix(" ✦") == "Precursor Drone"

    val isTreasureFishing: Boolean
        get() = fishingType == FishingType.TREASURE || (
            fishingType == FishingType.NORMAL && (
                isPrecursorDroneActive ||
                    (Clock.System.now() - lastPrecursorDroneAt) < 1.minutes
            )
        )

    private var hasTreasureHook = false
    private var lastPrecursorDroneAt: Instant = Instant.DISTANT_PAST

    private var totalFishingXp: Long = 0L

    var startFishing: Instant = Instant.DISTANT_PAST
        private set

    var lastFishingEvent: Instant = Instant.DISTANT_PAST
        private set

    var pausedAt: Instant? = null
        private set

    val isFishing: Boolean
        get() = startFishing != Instant.DISTANT_PAST

    val isPaused: Boolean
        get() = pausedAt != null

    val pausedDuration: Duration
        get() = pausedAt?.let { Clock.System.now() - it } ?: Duration.ZERO

    val duration: Duration
        get() {
            if (!isFishing) return Duration.ZERO
            return ((pausedAt ?: Clock.System.now()) - startFishing).coerceAtLeast(Duration.ZERO)
        }

    override fun onInitialize(scope: EventScope) {
        scope.registerArmorChangeEvent {
            updateFishingType()
        }

        scope.registerPetUpdateEvent { _, _, _ ->
            if (isPrecursorDroneActive) {
                lastPrecursorDroneAt = Clock.System.now()
            }
        }

        scope.registerItemUsedEvent { item ->
            if (!item.isFishingRod() || mc.player?.fishing != null) return@registerItemUsedEvent

            val tag = item[DataComponents.CUSTOM_DATA]?.copyTag()
            val hook = tag?.getCompound("hook")?.orElse(null)
            hasTreasureHook = hook?.getString("part")?.orElse(null) == "treasure_hook"
            updateFishingType()
        }

        scope.registerSkillXpUpdateEvent(SkillType.FISHING) { _, xp ->
            handleActivity()
            if (totalFishingXp != 0L && xp > totalFishingXp) {
                val diff = xp - totalFishingXp
                if (diff < 1_000_000L) {
                    xpTracker.addEvent(diff.toDouble())
                }
            }
            totalFishingXp = xp
        }

        totalFishingXp = SkillTracker.getSkillXp(SkillType.FISHING)

        scope.registerSeaCreatureCatchEvent { _, isDoubleHook, hotspot, _, _ ->
            handleActivity()
            lastHotspot = hotspot
            scTracker.addEvent(if (isDoubleHook) 2.0 else 1.0)
        }

        scope.registerTreasureCatchEvent { _, _, _ ->
            handleActivity()
        }

        scope.registerLocationEvent {
            lastHotspot = null
        }

        scope.registerKeybind {
            key = { GeneralFishing.pauseKeybind }
            onPress = { togglePause() }
        }

        scope.registerTickEvent(interval = 20) {
            val now = Clock.System.now()
            val limit = GeneralFishing.fishingTime.minutes

            if (isPrecursorDroneActive) {
                lastPrecursorDroneAt = now
            }

            if (isFishing && pausedAt == null && (now - lastFishingEvent) > limit) {
                if (GeneralFishing.pauseSessionOnWindowReached) {
                    pauseSession(lastFishingEvent)
                } else {
                    resetSession()
                }
            }
            
            xpTracker.update()
            scTracker.update()
            inkTracker.update()
        }
    }

    fun togglePause() {
        if (!isFishing) return
        if (isPaused) resumeSession() else pauseSession()
    }

    fun pauseSession(at: Instant = Clock.System.now()) {
        if (!isFishing || isPaused) return
        pausedAt = at
        FishingSessionPauseEventManager.runTasks()
    }

    fun resumeSession() {
        if (!isFishing || !isPaused) return
        handleActivity()
    }

    fun handleActivity() {
        val now = Clock.System.now()
        val isStarting = startFishing == Instant.DISTANT_PAST
        val wasPaused = isPaused
        if (isStarting) {
            startFishing = now
        } else {
            pausedAt?.let {
                val pausedDuration = now - it
                startFishing += pausedDuration
            }
            pausedAt = null
        }
        lastFishingEvent = now

        if (isStarting) {
            FishingSessionStartEventManager.runTasks()
        } else if (wasPaused) {
            FishingSessionResumeEventManager.runTasks()
        }
    }

    fun resetSession() {
        val wasFishing = isFishing
        startFishing = Instant.DISTANT_PAST
        lastFishingEvent = Instant.DISTANT_PAST
        pausedAt = null
        lastHotspot = null
        hasTreasureHook = false
        lastPrecursorDroneAt = Instant.DISTANT_PAST
        updateFishingType()
        totalFishingXp = SkillTracker.getSkillXp(SkillType.FISHING)

        scTracker.reset()
        scTracker.update()

        InkSessionTracker.resetSession()
        inkTracker.reset()
        inkTracker.update()

        xpTracker.reset()
        xpTracker.update()

        if (wasFishing) {
            FishingSessionEndEventManager.runTasks()
        }
    }

    private fun updateFishingType() {
        val newType = when {
            hasTreasureHook -> FishingType.TREASURE
            isWearingTrophyHunterArmor() -> FishingType.TROPHY
            else -> FishingType.NORMAL
        }
        if (newType == fishingType) return

        fishingType = newType
        FishingSessionUpdatedEventManager.runTasks(newType)
    }

    @Command
    object ResetCommand : SimpleCommand("rfuresetsession") {
        override val description: String = "Resets your current fishing session."
        override fun execute(context: CommandContext<FabricClientCommandSource>): Int {
            resetSession()
            context.source.sendFeedback(
                TextUtils.rfuLiteral("Your fishing session has been reset!", TextStyle(TextColor.LIGHT_GREEN))
            )
            return 1
        }
    }

    @Command
    object ResetXpCommand : SimpleCommand("rfuresetxph") {
        override val description: String = "Resets your current Xp/h tracker."
        override fun execute(context: CommandContext<FabricClientCommandSource>): Int {
            xpTracker.reset()
            totalFishingXp = SkillTracker.getSkillXp(SkillType.FISHING)
            context.source.sendFeedback(
                TextUtils.rfuLiteral("The Xp/h tracker has been reset!", TextStyle(TextColor.LIGHT_GREEN))
            )
            return 1
        }
    }

    @Command
    object ResetScCommand : SimpleCommand("rfuresetsch") {
        override val description: String = "Resets your current SC/h tracker."
        override fun execute(context: CommandContext<FabricClientCommandSource>): Int {
            scTracker.reset()
            context.source.sendFeedback(
                TextUtils.rfuLiteral("The SC/h tracker has been reset!", TextStyle(TextColor.LIGHT_GREEN))
            )
            return 1
        }
    }
}
