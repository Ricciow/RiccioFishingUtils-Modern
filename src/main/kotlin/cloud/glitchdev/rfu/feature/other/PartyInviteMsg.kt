package cloud.glitchdev.rfu.feature.other

import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.config.categories.PartySettings
import cloud.glitchdev.rfu.constants.text.TextColor
import cloud.glitchdev.rfu.constants.text.TextEffects
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.chat.registerGameEvent
import cloud.glitchdev.rfu.feature.Feature
import cloud.glitchdev.rfu.feature.RFUFeature
import cloud.glitchdev.rfu.utils.Chat
import cloud.glitchdev.rfu.utils.Coroutines
import cloud.glitchdev.rfu.utils.TextUtils
import cloud.glitchdev.rfu.utils.dsl.isIgnored
import cloud.glitchdev.rfu.utils.dsl.isUser
import cloud.glitchdev.rfu.utils.dsl.toExactRegex
import kotlinx.coroutines.delay
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.chat.Style
import kotlin.time.Duration.Companion.milliseconds

@RFUFeature
object PartyInviteMsg : Feature {
    val INVITE_REGEX = """^((lf|any(one)?|who('s)?)\s(((cish|fish|ink)(ing|ers?)?)|((crimson\s|ci\s)?p(arty|arties)?(\sinv(ite)?)?)|inv(ite)?)|p(arty)?|inv(ite)?|((p(arty)?|inv(ite)?)\sme)|(parties)|me+(\sme+)*)[?.!]?$""".toRegex(RegexOption.IGNORE_CASE)
    private const val PLAYER_REGEX = """(?:\[\d+\](?: .) )?(?:\[[A-Z]+\+*\] )?(\w{3,16})(?: \[\w+\])?"""
    val CHAT_REGEX = """(?:(Guild|Officer|Co-op) > )?$PLAYER_REGEX: (.+)""".toRegex()
    val BOOP_REGEX = """From $PLAYER_REGEX: Boop!""".toExactRegex()

    private val ME_ONLY_REGEX = """^(me+(\sme+)*)[?.!]?$""".toRegex(RegexOption.IGNORE_CASE)

    override fun onInitialize(scope: EventScope) {
        scope.registerGameEvent(CHAT_REGEX) { _, _, _, matches ->
            if (!PartySettings.partyInviteMsgs) return@registerGameEvent

            val groups = matches?.groupValues ?: return@registerGameEvent
            if (groups.size < 2) return@registerGameEvent

            val messageText = groups.last()
            val playerName = groups[groups.size - 2]
            val chatType = if (groups.size >= 3) groups[groups.size - 3] else ""

            if (!INVITE_REGEX.matches(messageText)) return@registerGameEvent
            if (playerName.isUser() || playerName.isIgnored()) return@registerGameEvent

            val isMeMessage = ME_ONLY_REGEX.matches(messageText)
            val isPrivateChat = chatType.isNotEmpty()

            if (isMeMessage && !isPrivateChat) return@registerGameEvent

            sendInviteMessage(scope, playerName)
        }

        scope.registerGameEvent(BOOP_REGEX) { _, _, _, matches ->
            if (!PartySettings.partyInviteMsgs) return@registerGameEvent
            val player = matches?.groupValues?.getOrNull(1) ?: return@registerGameEvent
            if (player.isUser() || player.isIgnored()) return@registerGameEvent
            sendInviteMessage(scope, player)
        }
    }

    private fun sendInviteMessage(scope: EventScope, playerName : String) {
        val message = TextUtils.rfuLiteral("[Party $playerName]", TextColor.LIGHT_GREEN, TextEffects.BOLD)
            .withStyle(
                Style.EMPTY
                    .withHoverEvent(HoverEvent.ShowText(Component.literal("/p $playerName")))
                    .withClickEvent(ClickEvent.RunCommand("/p $playerName"))
            )

        Coroutines.launch(scope) {
            delay(10.milliseconds)
            mc.execute {
                Chat.sendMessage(message)
            }
        }
    }
}