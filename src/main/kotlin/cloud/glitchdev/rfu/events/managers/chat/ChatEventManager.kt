package cloud.glitchdev.rfu.events.managers.chat

import cloud.glitchdev.rfu.events.AbstractEventManager
import cloud.glitchdev.rfu.events.EventManager
import cloud.glitchdev.rfu.utils.dsl.toUnformattedString
import net.minecraft.network.chat.Component

@EventManager(register = false, generateRegistration = false)
object ChatEventManager : AbstractEventManager<(text: Component, plainText: String) -> Boolean, ChatEventManager.ChatEvent>() {
    override val runTasks: (text: Component, plainText: String) -> Boolean = { text, plainText ->
        var result = true
        for (event in tasks) {
            safeExecution {
                if (!event.callback(text, plainText)) result = false
            }
        }
        result
    }

    fun runTasks(text: Component): Boolean {
        if (tasks.isEmpty()) return true
        return runTasks(text, text.toUnformattedString())
    }

    class ChatEvent(
        priority: Int = DEFAULT_EVENT_PRIORITY,
        callback: (text: Component, plainText: String) -> Boolean
    ) : ManagedTask<(text: Component, plainText: String) -> Boolean, ChatEvent>(priority, callback) {
        override fun register() = submitTask(this)
        override fun unregister() = removeTask(this)
    }
}
