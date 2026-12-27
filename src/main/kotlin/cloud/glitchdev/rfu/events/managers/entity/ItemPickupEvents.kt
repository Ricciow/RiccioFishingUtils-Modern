package cloud.glitchdev.rfu.events.managers.entity

import cloud.glitchdev.rfu.events.AbstractEventManager
import cloud.glitchdev.rfu.events.EventManager
import net.minecraft.world.entity.item.ItemEntity

@EventManager(register = false)
object ItemPickupEvents : AbstractEventManager<(collectorId: Int, item: ItemEntity, amount: Int) -> Unit, ItemPickupEvents.ItemPickupEvent>() {
    override val runTasks: (Int, ItemEntity, Int) -> Unit = { collectorId, item, amount ->
        safeExecution {
            tasks.forEach { task -> task.callback(collectorId, item, amount) }
        }
    }

    class ItemPickupEvent(
        priority: Int = DEFAULT_EVENT_PRIORITY,
        callback: (collectorId: Int, item: ItemEntity, amount: Int) -> Unit
    ) : ManagedTask<(collectorId: Int, item: ItemEntity, amount: Int) -> Unit, ItemPickupEvent>(priority, callback) {
        override fun register() = submitTask(this)
        override fun unregister() = removeTask(this)
    }
}
