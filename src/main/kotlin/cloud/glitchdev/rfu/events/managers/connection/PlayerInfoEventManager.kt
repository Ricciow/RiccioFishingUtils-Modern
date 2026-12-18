package cloud.glitchdev.rfu.events.managers.connection

import cloud.glitchdev.rfu.events.AbstractEventManager
import cloud.glitchdev.rfu.events.EventManager
import net.hypixel.modapi.packet.impl.clientbound.ClientboundPlayerInfoPacket

@EventManager(register = false)
object PlayerInfoEventManager : AbstractEventManager<(ClientboundPlayerInfoPacket) -> Unit, PlayerInfoEventManager.PlayerInfoEvent>() {
    override val runTasks: (ClientboundPlayerInfoPacket) -> Unit = { packet ->
        safeExecution {
            for (task in tasks) {
                task.callback(packet)
            }
        }
    }

    class PlayerInfoEvent(
        override var priority: Int = DEFAULT_EVENT_PRIORITY,
        callback: (ClientboundPlayerInfoPacket) -> Unit,
    ) : ManagedTask<(ClientboundPlayerInfoPacket) -> Unit, PlayerInfoEvent>(priority, callback) {
        override fun register() = submitTask(this)
        override fun unregister() = removeTask(this)
    }
}