package cloud.glitchdev.rfu.feature.other.ignore

import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.constants.chat.RegexConstants.PLAYER_REGEX
import cloud.glitchdev.rfu.constants.text.TextColor
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.chat.registerGameEvent
import cloud.glitchdev.rfu.feature.Feature
import cloud.glitchdev.rfu.feature.RFUFeature
import cloud.glitchdev.rfu.utils.Chat
import cloud.glitchdev.rfu.utils.Coroutines
import cloud.glitchdev.rfu.utils.TextUtils
import cloud.glitchdev.rfu.utils.World
import cloud.glitchdev.rfu.utils.dsl.isIgnored
import cloud.glitchdev.rfu.utils.dsl.removeRankTag
import cloud.glitchdev.rfu.utils.dsl.toExactRegex
import kotlinx.coroutines.delay
import net.minecraft.network.chat.Component
import kotlin.time.Duration.Companion.milliseconds

@RFUFeature
object HypixelIgnoreSync : Feature {
    private val BLOCKED_REGEX = """Blocked ($PLAYER_REGEX)\.""".toExactRegex()
    private val UNBLOCKED_REGEX = """Unblocked ($PLAYER_REGEX)\.""".toExactRegex()
    private val REMOVED_ALL_REGEX = """Removed all blocked players\.""".toExactRegex()

    override fun onInitialize(scope: EventScope) {
        scope.registerGameEvent(BLOCKED_REGEX) { _, _, _, matches ->
            if (!World.isOnHypixel) return@registerGameEvent
            val username = matches?.groupValues?.getOrNull(1)?.removeRankTag()?.trim() ?: return@registerGameEvent
            handleHypixelBlocked(scope, username)
        }

        scope.registerGameEvent(UNBLOCKED_REGEX) { _, _, _, matches ->
            if (!World.isOnHypixel) return@registerGameEvent
            val username = matches?.groupValues?.getOrNull(1)?.removeRankTag()?.trim() ?: return@registerGameEvent
            handleHypixelUnblocked(scope, username)
        }

        scope.registerGameEvent(REMOVED_ALL_REGEX) { _, _, _, _ ->
            if (!World.isOnHypixel) return@registerGameEvent
            handleHypixelRemovedAll(scope)
        }
    }

    private fun handleHypixelBlocked(scope: EventScope, username: String) {
        if (!IgnoreUtils.isValidUsername(username) || IgnoreUtils.isSelf(username) || username.isIgnored()) return

        val message = TextUtils.rfuLiteral(
            "Also ignore ${TextColor.GOLD}$username${TextColor.YELLOW} in RFU? ",
            TextColor.YELLOW
        ).append(
            IgnoreUtils.clickableButton(
                label = "Ignore",
                command = "/rfuignore add $username",
                hover = "Click to add $username to /rfuignore",
                color = TextColor.LIGHT_GREEN
            )
        )
        sendAfterChat(scope, message)
    }

    private fun handleHypixelUnblocked(scope: EventScope, username: String) {
        if (!username.isIgnored()) return
        val displayName = IgnoreUtils.getIgnoredEntry().findExact(username) ?: username

        val message = TextUtils.rfuLiteral(
            "Also remove ${TextColor.GOLD}$displayName${TextColor.YELLOW} from RFU ignore? ",
            TextColor.YELLOW
        ).append(
            IgnoreUtils.clickableButton(
                label = "Remove",
                command = "/rfuignore remove $displayName",
                hover = "Click to remove $displayName from /rfuignore",
                color = TextColor.LIGHT_RED
            )
        )
        sendAfterChat(scope, message)
    }

    private fun handleHypixelRemovedAll(scope: EventScope) {
        val count = IgnoreUtils.getIgnoredEntry().size()
        if (count == 0) return

        val message = TextUtils.rfuLiteral(
            "Also clear all ${TextColor.GOLD}$count${TextColor.YELLOW} user(s) from RFU ignore? ",
            TextColor.YELLOW
        ).append(
            IgnoreUtils.clickableButton(
                label = "Clear",
                command = "/rfuignore removeall confirm",
                hover = "Click to clear all $count user(s) from /rfuignore",
                color = TextColor.LIGHT_RED
            )
        )
        sendAfterChat(scope, message)
    }

    private fun sendAfterChat(scope: EventScope, message: Component) {
        Coroutines.launch(scope) {
            delay(10.milliseconds)
            mc.execute {
                Chat.sendMessage(message)
            }
        }
    }
}
