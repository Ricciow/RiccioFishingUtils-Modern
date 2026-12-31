package cloud.glitchdev.rfu.feature.other.ignore

import cloud.glitchdev.rfu.constants.text.TextColor
import cloud.glitchdev.rfu.utils.TextUtils
import cloud.glitchdev.rfu.utils.command.AbstractCommand
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource

object RemoveIgnoreSubCommand : AbstractCommand("remove") {
    override val description: String = "Remove a user from the ignore list"

    override fun build(builder: LiteralArgumentBuilder<FabricClientCommandSource>) {
        builder.then(
            arg("username", StringArgumentType.word())
                .suggests { _, suggestionsBuilder ->
                    val remaining = suggestionsBuilder.remainingLowerCase
                    IgnoreUtils.getRemoveSuggestions()
                        .filter { it.lowercase().contains(remaining) }
                        .forEach { suggestionsBuilder.suggest(it) }
                    suggestionsBuilder.buildFuture()
                }
                .executes { context ->
                    val username = StringArgumentType.getString(context, "username").trim()
                    (val removed, val displayName) = IgnoreUtils.remove(username)
                    if (removed) {
                        val message = TextUtils.rfuLiteral(
                            "Removed ${TextColor.GOLD}$displayName${TextColor.LIGHT_GREEN} from the ignore list. ",
                            TextColor.LIGHT_GREEN
                        ).append(
                            IgnoreUtils.clickableButton(
                                label = "Undo",
                                command = "/rfuignore add $displayName",
                                hover = "Click to add $displayName back to /rfuignore",
                                color = TextColor.YELLOW
                            )
                        )
                        context.source.sendFeedback(message)
                    } else {
                        context.source.sendFeedback(
                            TextUtils.rfuLiteral(
                                "${TextColor.GOLD}$username${TextColor.YELLOW} is not in the ignore list.",
                                TextColor.YELLOW
                            )
                        )
                    }
                    1
                }
        )
    }
}
