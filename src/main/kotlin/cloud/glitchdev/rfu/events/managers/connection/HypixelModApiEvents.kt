package cloud.glitchdev.rfu.events.managers.connection

import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.AutoRegister
import cloud.glitchdev.rfu.events.RegisteredEvent
import net.hypixel.modapi.HypixelModAPI
import net.hypixel.modapi.packet.impl.clientbound.ClientboundHelloPacket
import net.hypixel.modapi.packet.impl.clientbound.ClientboundPlayerInfoPacket
import net.hypixel.modapi.packet.impl.clientbound.event.ClientboundLocationPacket

@AutoRegister
object HypixelModApiEvents : RegisteredEvent {
    val hypixelModAPI : HypixelModAPI = HypixelModAPI.getInstance()

    override fun register(scope: EventScope) {
        hypixelModAPI.createHandler(ClientboundHelloPacket::class.java) { event ->
            HelloEventManager.runTasks(event)
        }

        hypixelModAPI.createHandler(ClientboundLocationPacket::class.java) { event ->
            LocationEventManager.runTasks(event)
        }

        hypixelModAPI.createHandler(ClientboundPlayerInfoPacket::class.java) { event ->
            PlayerInfoEventManager.runTasks(event)
        }

        hypixelModAPI.subscribeToEventPacket(ClientboundLocationPacket::class.java)
    }

}