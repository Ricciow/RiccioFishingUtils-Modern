package cloud.glitchdev.rfu.feature.cosmetics

import cloud.glitchdev.rfu.config.categories.BackendSettings
import cloud.glitchdev.rfu.config.categories.OtherSettings
import cloud.glitchdev.rfu.constants.text.TextColor
import cloud.glitchdev.rfu.constants.text.TextEffects
import cloud.glitchdev.rfu.constants.text.TextStyle
import cloud.glitchdev.rfu.gui.window.CosmeticsWindow
import cloud.glitchdev.rfu.utils.TextUtils
import cloud.glitchdev.rfu.utils.World
import cloud.glitchdev.rfu.utils.command.Command
import cloud.glitchdev.rfu.utils.command.SimpleCommand
import cloud.glitchdev.rfu.utils.network.CosmeticsWebSocket
import cloud.glitchdev.rfu.utils.network.WebSocketClient
import com.mojang.brigadier.context.CommandContext
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource
import net.minecraft.client.gui.screens.Screen
import net.minecraft.network.chat.Component

@Command
object CosmeticsCommand : SimpleCommand("rfucosmetics") {
    override val description = "Opens the RFU name cosmetics editor."

    override fun execute(context: CommandContext<FabricClientCommandSource>): Int {
        openEditor(sendFeedback = context.source::sendFeedback)
        return 1
    }

    fun openEditor(parentScreen: Screen? = null, sendFeedback: (Component) -> Unit): Boolean {
        if (!OtherSettings.cosmeticsEnabled) {
            sendFeedback(TextUtils.rfuLiteral("Enable cosmetics in RFU settings to open the editor.", TextColor.LIGHT_RED))
            return false
        }
        if (!BackendSettings.backendAccepted) {
            sendFeedback(TextUtils.backendAcceptMessage())
            return false
        }
        if (!World.isInSkyblock) {
            sendFeedback(
                TextUtils.rfuLiteral(
                    "Must be in skyblock to use this feature!",
                    TextStyle(TextColor.LIGHT_RED, TextEffects.UNDERLINE)
                )
            )
            return false
        }
        if (!WebSocketClient.isConnected && !CosmeticsManager.hasSyncedPersonalState) {
            sendFeedback(
                TextUtils.rfuLiteral(
                    "Not connected to RFU Backend! ${WebSocketClient.connectionStatus}",
                    TextColor.LIGHT_RED
                )
            )
            return false
        }
        if (WebSocketClient.isConnected && !CosmeticsManager.hasSyncedPersonalState) {
            CosmeticsWebSocket.requestPersonalState()
        }
        CosmeticsWindow.open(parentScreen)
        return true
    }
}