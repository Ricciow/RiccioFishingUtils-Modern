package cloud.glitchdev.rfu.events.managers.render

import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.AbstractEventManager
import cloud.glitchdev.rfu.events.EventManager
import cloud.glitchdev.rfu.events.RegisteredEvent
import cloud.glitchdev.rfu.utils.RFULogger
import cloud.glitchdev.rfu.utils.dsl.getResource
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements
import net.minecraft.client.gui.GuiGraphicsExtractor

/**
 * Manages HUD rendering tasks.
 *
 * Callback Signature: (DrawContext, tickDelta: Float) -> Unit
 */
@EventManager
object HudRenderEvents : AbstractEventManager<(GuiGraphicsExtractor, Float) -> Unit, HudRenderEvents.HudRenderEvent>(), RegisteredEvent {
    private val HUD_ID = getResource("hud_renderer")

    override fun register(scope: EventScope) {
        try {
            HudElementRegistry.attachElementBefore(
                VanillaHudElements.CHAT,
                HUD_ID
            //? if >=26.4 {
            ) { context ->
                runTasks(context, context.partialTicks())
            //?} else {
            /*) { context, tick ->
                runTasks(context, tick.getGameTimeDeltaPartialTick(true))
            *///?}
            }
        } catch (e: IllegalArgumentException) {
            RFULogger.error("HUD layer with identifier $HUD_ID already exists or failed to register", e)
        } catch (e: Exception) {
            RFULogger.error("Failed to register HUD element", e)
        }
    }

    override val runTasks: (GuiGraphicsExtractor, Float) -> Unit = { context, tickDelta ->
        safeExecution {
            for (task in tasks) {
                task.callback(context, tickDelta)
            }
        }
    }

    class HudRenderEvent(
        priority: Int,
        callback: (GuiGraphicsExtractor, Float) -> Unit
    ) : ManagedTask<(GuiGraphicsExtractor, Float) -> Unit, HudRenderEvent>(priority, callback) {
        override fun register() = submitTask(this)
        override fun unregister() = removeTask(this)
    }
}