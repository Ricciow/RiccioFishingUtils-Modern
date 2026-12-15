package cloud.glitchdev.rfu.events.managers.connection

import cloud.glitchdev.rfu.events.AbstractEventManager
import cloud.glitchdev.rfu.events.EventManager
import net.hypixel.modapi.packet.impl.clientbound.ClientboundHelloPacket

@EventManager(register = false)
object HelloEventManager : AbstractEventManager<(ClientboundHelloPacket) -> Unit, HelloEventManager.HelloEvent>() {
    override val runTasks: (ClientboundHelloPacket) -> Unit = { packet ->
        safeExecution {
            for (task in tasks) {
                task.callback(packet)
            }
        }
    }

    class HelloEvent(
        override var priority: Int = DEFAULT_EVENT_PRIORITY,
        callback: (ClientboundHelloPacket) -> Unit,
    ) : ManagedTask<(ClientboundHelloPacket) -> Unit, HelloEvent>(priority, callback) {
        override fun register() = submitTask(this)
        override fun unregister() = removeTask(this)
    }
}
