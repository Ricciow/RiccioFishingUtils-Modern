package cloud.glitchdev.rfu.feature.other.ignore

import cloud.glitchdev.rfu.constants.text.TextColor
import cloud.glitchdev.rfu.utils.TextUtils
import cloud.glitchdev.rfu.utils.command.AbstractCommand
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource

object AddIgnoreSubCommand : AbstractCommand("add") {
    override val description: String = "Add a user to the ignore list"

    override fun build(builder: LiteralArgumentBuilder<FabricClientCommandSource>) {
        builder.then(
            arg("username", StringArgumentType.word())
                .suggests { _, suggestionsBuilder ->
                    val remaining = suggestionsBuilder.remainingLowerCase
                    IgnoreUtils.getAddSuggestions()
                        .filter { it.lowercase().contains(remaining) }
                        .forEach { suggestionsBuilder.suggest(it) }
                    suggestionsBuilder.buildFuture()
                }
                .executes { context ->
                    val username = StringArgumentType.getString(context, "username").trim()
                    when (IgnoreUtils.add(username)) {
                        IgnoreUtils.AddResult.ADDED -> {
                            val message = TextUtils.rfuLiteral(
                                "Added ${TextColor.GOLD}$username${TextColor.LIGHT_GREEN} to the ignore list. ",
                                TextColor.LIGHT_GREEN
                            ).append(
                                IgnoreUtils.clickableButton(
                                    label = "Undo",
                                    command = "/rfuignore remove $username",
                                    hover = "Click to remove $username from /rfuignore",
                                    color = TextColor.YELLOW
                                )
                            )
                            context.source.sendFeedback(message)
                        }
                        IgnoreUtils.AddResult.ALREADY_IGNORED -> {
                            context.source.sendFeedback(
                                TextUtils.rfuLiteral(
                                    "${TextColor.GOLD}$username${TextColor.YELLOW} is already in the ignore list.",
                                    TextColor.YELLOW
                                )
                            )
                        }
                        IgnoreUtils.AddResult.INVALID_USERNAME -> {
                            context.source.sendFeedback(
                                TextUtils.rfuLiteral(
                                    "${TextColor.GOLD}$username${TextColor.LIGHT_RED} is not a valid Minecraft username.",
                                    TextColor.LIGHT_RED
                                )
                            )
                        }
                        IgnoreUtils.AddResult.SELF_IGNORED -> {
                            context.source.sendFeedback(
                                TextUtils.rfuLiteral("You cannot ignore yourself.", TextColor.LIGHT_RED)
                            )
                        }
                    }
                    1
                }
        )
    }
}
