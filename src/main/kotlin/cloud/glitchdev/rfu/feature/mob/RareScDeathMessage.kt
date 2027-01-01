package cloud.glitchdev.rfu.feature.mob

import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.config.categories.SeaCreatureConfig
import cloud.glitchdev.rfu.constants.fishing.BobbinTimeBonus
import cloud.glitchdev.rfu.constants.fishing.SeaCreatures
import cloud.glitchdev.rfu.constants.text.TextColor
import cloud.glitchdev.rfu.data.catches.CatchTracker
import cloud.glitchdev.rfu.data.mob.MobManager
import cloud.glitchdev.rfu.data.mob.SkyblockEntity
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.connection.registerDisconnectEvent
import cloud.glitchdev.rfu.events.managers.connection.registerJoinEvent
import cloud.glitchdev.rfu.events.managers.connection.registerLocationEvent
import cloud.glitchdev.rfu.events.managers.entity.registerMobDeathEvent
import cloud.glitchdev.rfu.events.managers.entity.registerMobDisposeEvent
import cloud.glitchdev.rfu.events.managers.fishing.SeaCreaturePersonalBestEvents
import cloud.glitchdev.rfu.events.managers.lifecycle.registerTickEvent
import cloud.glitchdev.rfu.feature.Feature
import cloud.glitchdev.rfu.feature.RFUFeature
import cloud.glitchdev.rfu.feature.fishing.BobbinTime
import cloud.glitchdev.rfu.utils.Chat
import cloud.glitchdev.rfu.utils.TextUtils
import cloud.glitchdev.rfu.utils.dsl.toReadableString
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.chat.Style
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Instant

@RFUFeature
object RareScDeathMessage : Feature {
    private const val FIERY_SCUTTLER = "Fiery Scuttler"
    private const val SCUTTLERS_PER_GROUP = 6
    private const val FLUSH_DELAY_TICKS = 6
    private val encouragements = listOf("Amazing", "Incredible", "Outstanding", "Fantastic", "Brilliant", "Unreal")

    private class PendingScuttlerGroup(
        val sc: SeaCreatures,
        var earliestCreatedAt: Instant,
        var lastDiedAt: Instant,
        val entities: MutableSet<SkyblockEntity> = mutableSetOf(),
        var hasOwn: Boolean = false,
        var hasNormalDeath: Boolean = false,
        var lastBobbinSnapshot: BobbinTime.BobbinTimeSnapshot? = null,
    ) {
        val count: Int get() = entities.size
    }

    override fun onInitialize(scope: EventScope) {
        var pendingScuttlers: PendingScuttlerGroup? = null
        var ticksWithoutAliveScuttlers = 0

        fun reset() {
            pendingScuttlers = null
            ticksWithoutAliveScuttlers = 0
        }

        fun onMobDeath(entities: Set<SkyblockEntity>, isDisposal: Boolean = false) {
            val now = Clock.System.now()
            val player = mc.player ?: return
            val level = mc.level

            entities.forEach { entity ->
                val sc = SeaCreatures.get(entity.sbName) ?: return@forEach
                if (isDisposal && entity.isDying) return@forEach
                if (level != null && entity.modelEntity.level() !== level) return@forEach
                if (player.distanceTo(entity.modelEntity) > 40f) return@forEach

                val bobbinSnapshot = if (SeaCreatureConfig.bobbinTimeDeathMessage) {
                    BobbinTime.captureCurrentSnapshot(player)
                } else {
                    null
                }

                if (isFieryScuttler(entity)) {
                    val group = pendingScuttlers ?: PendingScuttlerGroup(
                        sc = sc,
                        earliestCreatedAt = entity.createdAt,
                        lastDiedAt = now,
                    ).also { pendingScuttlers = it }

                    if (!group.entities.add(entity)) return@forEach
                    if (entity.createdAt < group.earliestCreatedAt) {
                        group.earliestCreatedAt = entity.createdAt
                    }
                    if (now > group.lastDiedAt) {
                        group.lastDiedAt = now
                    }
                    if (entity.isOwn()) group.hasOwn = true
                    if (!isDisposal) group.hasNormalDeath = true
                    group.lastBobbinSnapshot = bobbinSnapshot
                    ticksWithoutAliveScuttlers = 0

                    if (group.count >= SCUTTLERS_PER_GROUP) {
                        pendingScuttlers = null
                        emitScuttlerGroup(group)
                    }
                    return@forEach
                }

                val duration = now - entity.createdAt
                emitDeathMessage(
                    sc = sc,
                    name = entity.sbName,
                    duration = duration,
                    allowPersonalBest = !isDisposal && entity.isOwn(),
                    bobbinSnapshot = bobbinSnapshot,
                )
            }
        }

        scope.registerMobDisposeEvent { entities ->
            onMobDeath(entities, isDisposal = true)
        }

        scope.registerMobDeathEvent { entities ->
            onMobDeath(entities)
        }

        scope.registerTickEvent {
            val group = pendingScuttlers ?: return@registerTickEvent
            if (MobManager.getEntities().any(::isFieryScuttler)) {
                ticksWithoutAliveScuttlers = 0
                return@registerTickEvent
            }
            ticksWithoutAliveScuttlers++
            if (ticksWithoutAliveScuttlers >= FLUSH_DELAY_TICKS) {
                pendingScuttlers = null
                ticksWithoutAliveScuttlers = 0
                emitScuttlerGroup(group)
            }
        }

        scope.registerLocationEvent(priority = 0) { reset() }
        scope.registerJoinEvent(priority = 0) { reset() }
        scope.registerDisconnectEvent(priority = 0) { reset() }
        scope.onClose { reset() }
    }

    private fun emitScuttlerGroup(group: PendingScuttlerGroup) {
        val duration = group.lastDiedAt - group.earliestCreatedAt
        val allowPersonalBest = group.count >= SCUTTLERS_PER_GROUP && group.hasNormalDeath && group.hasOwn
        emitDeathMessage(
            sc = group.sc,
            name = group.sc.scName,
            duration = duration,
            allowPersonalBest = allowPersonalBest,
            bobbinSnapshot = group.lastBobbinSnapshot,
        )
    }

    private fun emitDeathMessage(
        sc: SeaCreatures,
        name: String,
        duration: Duration,
        allowPersonalBest: Boolean,
        bobbinSnapshot: BobbinTime.BobbinTimeSnapshot?,
    ) {
        val isPersonalBest = allowPersonalBest &&
            CatchTracker.catchHistory.registerKillTime(sc, duration.inWholeMilliseconds)

        if (isPersonalBest) {
            CatchTracker.catchesFile.save()
            SeaCreaturePersonalBestEvents.runTasks(sc, duration.inWholeMilliseconds)
        }
        if (!sc.special) return

        val showPersonalBest = isPersonalBest && SeaCreatureConfig.killTimePersonalBest

        val text = when {
            showPersonalBest -> "${TextColor.YELLOW}${encouragements.random()}! ${TextColor.GOLD}New ${TextColor.YELLOW}$name ${TextColor.GOLD}Personal Best! ${TextColor.YELLOW}${duration.toReadableString(true)}"
            SeaCreatureConfig.timeToKill -> "${TextColor.YELLOW}$name ${TextColor.GOLD}took ${TextColor.YELLOW}${duration.toReadableString(true)} ${TextColor.GOLD}to kill!"
            bobbinSnapshot != null -> "${TextColor.YELLOW}$name ${TextColor.GOLD}died!"
            else -> return
        }

        val message = TextUtils.rfuLiteral(text)
        if (bobbinSnapshot != null) {
            val amount = BobbinTimeBonus.formatAmount(bobbinSnapshot.buffPercentage)
            message.append(
                Component.literal(" ${TextColor.AQUAMARINE}(+$amount${BobbinTimeBonus.MAGIC_FIND.suffix})")
                    .withStyle(Style.EMPTY.withHoverEvent(HoverEvent.ShowText(buildBobbinHoverText(bobbinSnapshot))))
            )
        }

        Chat.sendMessage(message)
    }

    private fun buildBobbinHoverText(snapshot: BobbinTime.BobbinTimeSnapshot): Component {
        val text = buildString {
            append("${TextColor.AQUAMARINE}Bobbin' Time Bonus")
            if (snapshot.partyBobbers.isNotEmpty()) {
                val castCount = snapshot.partyBobbers.count { it.hasBobberCast }
                append("\n\n${TextColor.GOLD}Party Bobbers ${TextColor.GRAY}($castCount/${snapshot.partyBobbers.size}):")
                for ((val username, val hasBobberCast) in snapshot.partyBobbers) {
                    val color = if (hasBobberCast) TextColor.LIGHT_GREEN else TextColor.GRAY
                    append("\n${TextColor.DARK_GRAY}- $color$username")
                }
            }
        }
        return Component.literal(text)
    }

    private fun isFieryScuttler(entity: SkyblockEntity): Boolean = entity.sbName == FIERY_SCUTTLER
}
