package cloud.glitchdev.rfu.events.managers.chat

import cloud.glitchdev.rfu.events.AbstractEventManager
import cloud.glitchdev.rfu.events.EventManager
import cloud.glitchdev.rfu.utils.dsl.toUnformattedString
import net.minecraft.network.chat.Component

@EventManager(register = false, generateRegistration = false)
object GameEventManager : AbstractEventManager<(text: Component, plainText: String, overlay: Boolean) -> Boolean, GameEventManager.GameEvent>() {
    override val runTasks: (text: Component, plainText: String, overlay: Boolean) -> Boolean = { text, plainText, overlay ->
        var result = true
        for (event in tasks) {
            safeExecution {
                if (!event.callback(text, plainText, overlay)) result = false
            }
        }
        result
    }

    fun runTasks(text: Component, overlay: Boolean): Boolean {
        if (tasks.isEmpty()) return true
        return runTasks(text, text.toUnformattedString(), overlay)
    }

    class GameEvent(
        priority: Int = DEFAULT_EVENT_PRIORITY,
        callback: (text: Component, plainText: String, overlay: Boolean) -> Boolean
    ) : ManagedTask<(text: Component, plainText: String, overlay: Boolean) -> Boolean, GameEvent>(priority, callback) {
        override fun register() = submitTask(this)
        override fun unregister() = removeTask(this)
    }
}
