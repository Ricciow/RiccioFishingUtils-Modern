package cloud.glitchdev.rfu.feature.partyfinder.poll

import cloud.glitchdev.rfu.constants.text.TextColor
import cloud.glitchdev.rfu.utils.Chat
import cloud.glitchdev.rfu.utils.TextUtils
import cloud.glitchdev.rfu.utils.command.AbstractCommand
import cloud.glitchdev.rfu.utils.command.Command
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource

@Command
object PartyPollCommand : AbstractCommand("rfupoll") {
    override val description: String = "Starts or manages a party invite poll."

    override fun build(builder: LiteralArgumentBuilder<FabricClientCommandSource>) {
        builder
            .executes {
                Chat.sendMessage(
                    TextUtils.rfupfLiteral(
                        "Usage: /rfupoll <username> | clear",
                        TextColor.YELLOW
                    )
                )
                1
            }
            .then(
                lit("clear").executes {
                    PartyPollManager.clearAllPolls()
                    1
                }
            )
            .then(
                lit("vote")
                    .then(
                        lit("y").executes {
                            Chat.sendPartyMessage("y")
                            1
                        }
                    )
                    .then(
                        lit("n").executes {
                            Chat.sendPartyMessage("n")
                            1
                        }
                    )
            )
            .then(
                lit("pf").then(
                    arg("username", StringArgumentType.word()).executes { context ->
                        val username = StringArgumentType.getString(context, "username")
                        PartyPollManager.enqueuePoll(username, isPartyFinder = true)
                        1
                    }
                )
            )
            .then(
                arg("username", StringArgumentType.word()).executes { context ->
                    val username = StringArgumentType.getString(context, "username")
                    PartyPollManager.enqueuePoll(username, isPartyFinder = false)
                    1
                }
            )
    }
}
