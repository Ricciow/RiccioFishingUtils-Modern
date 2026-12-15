package cloud.glitchdev.rfu.events.managers.loot

import cloud.glitchdev.rfu.constants.fishing.RareDrops
import cloud.glitchdev.rfu.events.AbstractEventManager
import cloud.glitchdev.rfu.events.EventManager

@EventManager(register = false)
object RareDropEventManager : AbstractEventManager<(rareDrop: RareDrops, magicFind: Int?, mobName: String?) -> Unit, RareDropEventManager.RareDropEvent>() {
    override val runTasks: (RareDrops, Int?, String?) -> Unit = { rareDrop, magicFind, mobName ->
        safeExecution(mainThread = false) {
            tasks.forEach { event -> event.callback(rareDrop, magicFind, mobName) }
        }
    }

    class RareDropEvent(
        priority: Int = DEFAULT_EVENT_PRIORITY,
        callback: (rareDrop: RareDrops, magicFind: Int?, mobName: String?) -> Unit
    ) : ManagedTask<(rareDrop: RareDrops, magicFind: Int?, mobName: String?) -> Unit, RareDropEvent>(priority, callback) {
        override fun register() = submitTask(this)
        override fun unregister() = removeTask(this)
    }
}
