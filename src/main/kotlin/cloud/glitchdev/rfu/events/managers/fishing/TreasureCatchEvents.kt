package cloud.glitchdev.rfu.events.managers.fishing

import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.constants.chat.MessageTypes
import cloud.glitchdev.rfu.constants.fishing.TreasureTier
import cloud.glitchdev.rfu.constants.fishing.TrophyFish
import cloud.glitchdev.rfu.constants.fishing.TrophyFrog
import cloud.glitchdev.rfu.events.AbstractEventManager
import cloud.glitchdev.rfu.events.EventManager
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.RegisteredEvent
import cloud.glitchdev.rfu.events.managers.chat.registerGameEvent
import cloud.glitchdev.rfu.events.managers.connection.registerDisconnectEvent
import cloud.glitchdev.rfu.events.managers.connection.registerJoinEvent
import cloud.glitchdev.rfu.events.managers.connection.registerLocationEvent
import cloud.glitchdev.rfu.events.managers.entity.registerEntityAddedEvent
import cloud.glitchdev.rfu.events.managers.entity.registerItemPickupEvent
import cloud.glitchdev.rfu.events.managers.inventory.registerItemUsedEvent
import cloud.glitchdev.rfu.utils.Chat
import cloud.glitchdev.rfu.utils.World
import cloud.glitchdev.rfu.utils.dsl.toUnformattedString
import net.minecraft.ChatFormatting
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.item.ItemEntity
import net.minecraft.world.item.FishingRodItem
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.phys.Vec3
import kotlin.math.abs

@EventManager
object TreasureCatchEvents : AbstractEventManager<(item: ItemStack, amount: Int, tier: TreasureTier?) -> Unit, TreasureCatchEvents.TreasureCatchEvent>(), RegisteredEvent {
    private const val SPAWN_WINDOW_MS = 450L
    private const val REEL_TTL_MS = 2000L

    private val coinsRegex = Regex("""^([\d,]+)\s+Coins?$""", RegexOption.IGNORE_CASE)
    private val trophyTierSuffix = Regex("""\s+\(?(?:bronze|silver|gold|diamond)\)?$""")
    private val trophyNames = (TrophyFish.entries.map { it.displayName } + TrophyFrog.entries.map { it.displayName })
        .map { it.lowercase().replace('-', ' ') }
        .toSet()

    private val reels = ArrayDeque<Reel>()
    private val trackedItems = mutableMapOf<Int, Reel>()

    override fun register(scope: EventScope) {
        scope.registerItemUsedEvent { item ->
            if (!World.isInSkyblock || item.item !is FishingRodItem) return@registerItemUsedEvent
            val hook = mc.player?.fishing ?: return@registerItemUsedEvent
            val now = System.currentTimeMillis()
            prune(now)
            if (reels.lastOrNull()?.bobberId == hook.id) return@registerItemUsedEvent
            reels.addLast(Reel(hook.id, hook.position(), now))
        }

        scope.registerGameEvent(MessageTypes.TREASURES.regex) { _, _, _, match ->
            if (reels.isEmpty()) return@registerGameEvent
            val groups = match?.groupValues ?: return@registerGameEvent
            prune(System.currentTimeMillis())
            val reel = reels.lastOrNull() ?: return@registerGameEvent
            val tier = TreasureTier.valueOf(groups[1])
            val rawName = groups[2].trim()

            val coinsMatch = coinsRegex.matchEntire(rawName)
            if (coinsMatch != null) {
                val coins = coinsMatch.groupValues[1].replace(",", "").toIntOrNull() ?: return@registerGameEvent
                reels.remove(reel)
                trackedItems.values.removeAll { it === reel }
                runTasks(createCoinsStack(), coins, tier)
                return@registerGameEvent
            }

            reel.announcement = Announcement(
                normalize(rawName),
                rawName,
                tier,
                groups[3].replace(",", "").toIntOrNull() ?: 1
            )
        }

        scope.registerEntityAddedEvent { entity ->
            if (entity !is ItemEntity || reels.isEmpty()) return@registerEntityAddedEvent
            val now = System.currentTimeMillis()
            val pos = entity.position()
            val reel = reels.lastOrNull {
                now - it.time in 0..SPAWN_WINDOW_MS &&
                    it.pos.distanceToSqr(pos.x, it.pos.y, pos.z) <= 0.75 * 0.75 &&
                    abs(pos.y - it.pos.y) <= 1.25
            } ?: return@registerEntityAddedEvent
            trackedItems[entity.id] = reel
        }

        scope.registerItemPickupEvent { collectorId, entity, amount ->
            if (collectorId != mc.player?.id || amount <= 0) return@registerItemPickupEvent
            val reel = trackedItems.remove(entity.id) ?: return@registerItemPickupEvent
            if (System.currentTimeMillis() - reel.time > REEL_TTL_MS || entity.item.isEmpty) return@registerItemPickupEvent

            val name = normalize(entity.item.hoverName.toUnformattedString())
            if (isTrophy(name)) return@registerItemPickupEvent

            val isUnnamedHead = entity.item.item == Items.PLAYER_HEAD &&
                (entity.item[DataComponents.CUSTOM_NAME] == null || name == "player head")
            val announcement = reel.announcement?.takeIf { it.name == name || isUnnamedHead }
            if (announcement != null) {
                reel.announcement = null
                val item = if (isUnnamedHead) {
                    entity.item.copy().apply {
                        set(
                            DataComponents.CUSTOM_NAME,
                            Component.literal(announcement.displayName).withStyle { it.withItalic(false) }
                        )
                    }
                } else {
                    entity.item
                }
                runTasks(item, announcement.amount, announcement.tier)
            } else {
                runTasks(entity.item, entity.item.count, null)
            }
        }

        scope.registerJoinEvent { clear() }
        scope.registerDisconnectEvent { clear() }
        scope.registerLocationEvent { clear() }
        scope.onClose(::clear)
    }

    private fun prune(now: Long) {
        while (reels.isNotEmpty() && now - reels.first().time > REEL_TTL_MS) reels.removeFirst()
        trackedItems.values.removeAll { now - it.time > REEL_TTL_MS }
    }

    private fun normalize(name: String) = name.trim().lowercase().let {
        if (it == "enchanted raw cod") "enchanted cod" else it
    }

    private fun isTrophy(name: String) =
        name.replace('-', ' ').replace(trophyTierSuffix, "") in trophyNames

    private fun createCoinsStack(): ItemStack = ItemStack(Items.GOLD_NUGGET).apply {
        set(
            DataComponents.CUSTOM_NAME,
            Component.literal("Coins").withStyle { it.withItalic(false).withColor(ChatFormatting.GOLD) }
        )
    }

    private fun clear() {
        reels.clear()
        trackedItems.clear()
    }

    override val runTasks: (ItemStack, Int, TreasureTier?) -> Unit = { item, amount, tier ->
        safeExecution {
            tasks.forEach { it.callback(item.copy(), amount, tier) }
        }
    }

    class TreasureCatchEvent(
        priority: Int = DEFAULT_EVENT_PRIORITY,
        callback: (item: ItemStack, amount: Int, tier: TreasureTier?) -> Unit
    ) : ManagedTask<(item: ItemStack, amount: Int, tier: TreasureTier?) -> Unit, TreasureCatchEvent>(priority, callback) {
        override fun register() = submitTask(this)
        override fun unregister() = removeTask(this)
    }

    private data class Announcement(val name: String, val displayName: String, val tier: TreasureTier, val amount: Int)
    private class Reel(val bobberId: Int, val pos: Vec3, val time: Long, var announcement: Announcement? = null)
}
