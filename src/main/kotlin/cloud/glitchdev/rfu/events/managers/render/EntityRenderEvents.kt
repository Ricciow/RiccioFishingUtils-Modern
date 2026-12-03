package cloud.glitchdev.rfu.events.managers.render

import cloud.glitchdev.rfu.events.AbstractEventManager
import cloud.glitchdev.rfu.events.EventManager
import cloud.glitchdev.rfu.events.wrappers.Cancelable
import net.minecraft.client.renderer.culling.Frustum
import net.minecraft.world.entity.Entity

@EventManager(register = false)
object EntityRenderEvents : AbstractEventManager<(entity: Entity, frustum: Frustum, event: Cancelable<Boolean>) -> Unit, EntityRenderEvents.EntityRenderEvent>() {
    fun hasTasks(): Boolean = tasks.isNotEmpty()

    override val runTasks: (Entity, Frustum, Cancelable<Boolean>) -> Unit = { entity, frustum, event ->
        if (tasks.isNotEmpty()) {
            safeExecution {
                for (task in tasks) {
                    task.callback(entity, frustum, event)
                }
            }
        }
    }

    class EntityRenderEvent(
        priority: Int = DEFAULT_EVENT_PRIORITY,
        callback: (entity: Entity, frustum: Frustum, event: Cancelable<Boolean>) -> Unit
    ) : ManagedTask<(entity: Entity, frustum: Frustum, event: Cancelable<Boolean>) -> Unit, EntityRenderEvent>(priority, callback) {
        override fun register() = submitTask(this)
        override fun unregister() = removeTask(this)
    }
}
