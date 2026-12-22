package cloud.glitchdev.rfu.feature.debug

import cloud.glitchdev.rfu.events.managers.chat.ChatEventManager
import cloud.glitchdev.rfu.events.managers.chat.GameEventManager
import cloud.glitchdev.rfu.utils.Chat
import cloud.glitchdev.rfu.utils.command.AbstractCommand
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource
import net.minecraft.network.chat.Component

object Chat : AbstractCommand("chat") {
    override val description: String = "Sends a test message in chat which will be processed by ChatEvents."

    private val unicodeRegex = """\\u([0-9a-fA-F]{4})""".toRegex()

    override fun build(builder: LiteralArgumentBuilder<FabricClientCommandSource>) {
        builder
            .then(
                arg("message", StringArgumentType.greedyString())
                    .executes { context ->
                        val argument = StringArgumentType.getString(context, "message")

                        debugChat(argument)

                        1
                    }
            )
    }

    private fun decodeUnicodeEscapes(input: String): String {
        return unicodeRegex.replace(input) { matchResult ->
            val hex = matchResult.groupValues[1]
            hex.toInt(16).toChar().toString()
        }
    }

    fun debugChat(argument: String) {
        val decoded = decodeUnicodeEscapes(argument.removeSurrounding("\""))
        val text = Component.literal(decoded)
        Chat.sendMessage(text)
        val _ = ChatEventManager.runTasks(text)
        val _ = GameEventManager.runTasks(text, true)
        val _ = GameEventManager.runTasks(text, false)
    }
}
