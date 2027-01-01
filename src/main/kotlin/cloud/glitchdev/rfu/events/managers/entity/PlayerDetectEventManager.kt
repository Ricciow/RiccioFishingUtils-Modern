package cloud.glitchdev.rfu.events.managers.entity

import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.events.AbstractEventManager
import cloud.glitchdev.rfu.events.EventManager
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.RegisteredEvent
import cloud.glitchdev.rfu.events.managers.lifecycle.registerTickEvent
import cloud.glitchdev.rfu.utils.Tablist
import cloud.glitchdev.rfu.utils.dsl.toUnformattedString
import net.minecraft.world.entity.player.Player

@EventManager
object PlayerDetectEventManager : AbstractEventManager<(Set<Player>) -> Unit, PlayerDetectEventManager.PlayerDetectEvent>(), RegisteredEvent {
    override fun register(scope: EventScope) {
        scope.registerTickEvent(0, 20) { client ->
            if (!hasTasks()) return@registerTickEvent
            val world = client.level ?: return@registerTickEvent
            val user = mc.player ?: return@registerTickEvent

            val tablistNames = Tablist.getPlayerNames().toHashSet()
            val players = world.players().filterTo(HashSet()) {
                it !== user && it.name.toUnformattedString() in tablistNames
            }
            runTasks(players)
        }
    }

    override val runTasks: (Set<Player>) -> Unit = { players ->
        safeExecution {
            tasks.forEach { task -> task.callback(players) }
        }
    }

    class PlayerDetectEvent(
        priority: Int = DEFAULT_EVENT_PRIORITY,
        callback: (Set<Player>) -> Unit
    ) : ManagedTask<(Set<Player>) -> Unit, PlayerDetectEvent>(priority, callback) {
        override fun register() = submitTask(this)
        override fun unregister() = removeTask(this)
    }
}
