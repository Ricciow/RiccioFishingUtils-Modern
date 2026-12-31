package cloud.glitchdev.rfu.feature.other.ignore

import cloud.glitchdev.rfu.constants.text.TextColor
import cloud.glitchdev.rfu.utils.TextUtils
import cloud.glitchdev.rfu.utils.command.AbstractCommand
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource

object RemoveAllIgnoreSubCommand : AbstractCommand("removeall") {
    override val description: String = "Clear the entire ignore list"

    override fun build(builder: LiteralArgumentBuilder<FabricClientCommandSource>) {
        builder
            .executes { context ->
                val count = IgnoreUtils.getIgnoredEntry().size()
                if (count == 0) {
                    context.source.sendFeedback(
                        TextUtils.rfuLiteral("The ignore list is already empty.", TextColor.YELLOW)
                    )
                    return@executes 1
                }

                val message = TextUtils.rfuLiteral(
                    "Are you sure you want to remove all ${TextColor.GOLD}$count${TextColor.YELLOW} ignored user(s)? ",
                    TextColor.YELLOW
                ).append(
                    IgnoreUtils.clickableButton(
                        label = "Confirm",
                        command = "/rfuignore removeall confirm",
                        hover = "Click to clear all $count ignored user(s)",
                        color = TextColor.LIGHT_RED
                    )
                )
                context.source.sendFeedback(message)
                1
            }
            .then(
                lit("confirm").executes { context ->
                    val removed = IgnoreUtils.clear()
                    if (removed == 0) {
                        context.source.sendFeedback(
                            TextUtils.rfuLiteral("The ignore list is already empty.", TextColor.YELLOW)
                        )
                    } else {
                        context.source.sendFeedback(
                            TextUtils.rfuLiteral(
                                "Cleared ${TextColor.GOLD}$removed${TextColor.LIGHT_GREEN} user(s) from the ignore list.",
                                TextColor.LIGHT_GREEN
                            )
                        )
                    }
                    1
                }
            )
    }
}
