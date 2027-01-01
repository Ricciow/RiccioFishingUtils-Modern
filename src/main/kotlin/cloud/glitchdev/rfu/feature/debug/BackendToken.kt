package cloud.glitchdev.rfu.feature.debug

import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.constants.text.TextColor.LIGHT_GREEN
import cloud.glitchdev.rfu.constants.text.TextColor.LIGHT_RED
import cloud.glitchdev.rfu.constants.text.TextStyle
import cloud.glitchdev.rfu.utils.TextUtils
import cloud.glitchdev.rfu.utils.command.SimpleCommand
import cloud.glitchdev.rfu.utils.network.Network
import com.mojang.brigadier.context.CommandContext
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource

object BackendToken : SimpleCommand("backendtoken") {
    override val description: String = "Copies your RFU Back-end token to your clipboard."

    override fun execute(context: CommandContext<FabricClientCommandSource>): Int {
        val currentToken = Network.token
        if (currentToken != null) {
            mc.keyboardHandler.clipboard = currentToken
            context.source.sendFeedback(
                TextUtils.debugLiteral(
                    "Your rfu back-end token has been copied to your clipboard!",
                    TextStyle(LIGHT_GREEN)
                )
            )
        } else {
            context.source.sendFeedback(
                TextUtils.debugLiteral(
                    "You don't have a RFU back-end token!",
                    TextStyle(LIGHT_RED)
                )
            )
        }
        return 1
    }
}
