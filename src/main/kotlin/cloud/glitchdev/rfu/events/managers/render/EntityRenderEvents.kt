package cloud.glitchdev.rfu.events.managers.render

import cloud.glitchdev.rfu.events.AbstractEventManager
import cloud.glitchdev.rfu.events.EventManager
import net.minecraft.client.renderer.culling.Frustum
import net.minecraft.world.entity.Entity

@EventManager(register = false)
object EntityRenderEvents : AbstractEventManager<(entity: Entity, frustum: Frustum) -> Boolean, EntityRenderEvents.EntityRenderEvent>() {
    @Volatile
    private var taskSnapshot: Array<EntityRenderEvent> = emptyArray()

    override fun onTasksChanged() {
        taskSnapshot = tasks.toTypedArray()
    }

    override fun hasTasks(): Boolean = taskSnapshot.isNotEmpty()

    fun shouldRender(entity: Entity, frustum: Frustum): Boolean {
        val snapshot = taskSnapshot
        if (snapshot.isEmpty()) return true
        try {
            for (i in snapshot.indices) {
                if (!snapshot[i].callback(entity, frustum)) return false
            }
        } catch (e: Exception) {
            reportExecutionError(e)
        }
        return true
    }

    override val runTasks: (Entity, Frustum) -> Boolean = ::shouldRender

    class EntityRenderEvent(
        priority: Int = DEFAULT_EVENT_PRIORITY,
        callback: (entity: Entity, frustum: Frustum) -> Boolean
    ) : ManagedTask<(entity: Entity, frustum: Frustum) -> Boolean, EntityRenderEvent>(priority, callback) {
        override fun register() = submitTask(this)
        override fun unregister() = removeTask(this)
    }
}
