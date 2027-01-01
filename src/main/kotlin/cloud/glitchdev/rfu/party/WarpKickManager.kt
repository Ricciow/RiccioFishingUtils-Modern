package cloud.glitchdev.rfu.party

import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.chat.registerGameEvent
import cloud.glitchdev.rfu.events.managers.chat.registerSendCommandEvent
import cloud.glitchdev.rfu.events.managers.party.registerOnPartyChangeEvent
import cloud.glitchdev.rfu.constants.chat.RegexConstants.PLAYER_REGEX
import cloud.glitchdev.rfu.events.AutoRegister
import cloud.glitchdev.rfu.events.RegisteredEvent
import cloud.glitchdev.rfu.config.categories.PartySettings
import cloud.glitchdev.rfu.utils.Chat
import cloud.glitchdev.rfu.utils.Coroutines
import cloud.glitchdev.rfu.utils.Party
import cloud.glitchdev.rfu.utils.dsl.removeRankTag
import cloud.glitchdev.rfu.utils.dsl.toExactRegex
import kotlinx.coroutines.delay

@AutoRegister
object WarpKickManager : RegisteredEvent {
    private val kickList = mutableSetOf<String>()
    private val pendingRejoin = mutableSetOf<String>()
    private var lastKicker: String? = null
    private var lastKickTime: Long = 0

    fun toggleUser(username: String): Boolean {
        return if (kickList.contains(username)) {
            kickList.remove(username)
            false
        } else {
            kickList.add(username)
            true
        }
    }

    fun isUserOnList(username: String): Boolean = kickList.contains(username)

    val pendingRejoinCount: Int
        get() = pendingRejoin.count { it !in Party.members.keys }

    val kickListSize
        get() = kickList.size

    fun executeWarpWithKicks() {
        if (!Party.isLeader) {
            Chat.sendCommand("p warp")
            return
        }

        val currentMembers = Party.members.keys.toList()
        val usersToKick = kickList.filter { it in currentMembers }

        if (Party.members.size > 1 && usersToKick.size >= Party.members.size - 1) {
            Chat.sendPartyMessage("No need to warp. (Togglewarp ON)")
            return
        }

        if (usersToKick.isEmpty()) {
            Chat.sendCommand("p warp")
            return
        }

        usersToKick.forEach { user ->
            pendingRejoin.add(user)
            Chat.sendCommand("p kick $user")

            Coroutines.launch {
                delay(60000)
                if (pendingRejoin.remove(user)) {
                    kickList.remove(user)
                    Party.syncPartyFinderListing()
                }
            }
        }

        Chat.sendCommand("p warp")

        usersToKick.forEach { user ->
            Chat.sendCommand("p invite $user")
        }
    }

    override fun register(scope: EventScope) {
        scope.registerGameEvent("""You have been kicked from the party by ($PLAYER_REGEX)\s*""".toExactRegex()) { _, _, _, matches ->
            val kicker = matches?.groupValues?.getOrNull(1)?.removeRankTag() ?: return@registerGameEvent
            lastKicker = kicker
            lastKickTime = System.currentTimeMillis()
        }

        scope.registerGameEvent("""-----------------------------------------------------\n($PLAYER_REGEX) has invited you to join their party!\nYou have 60 seconds to accept\. Click here to join!\n-----------------------------------------------------""".toExactRegex()) { _, _, _, matches ->
            val inviter = matches?.groupValues?.getOrNull(1)?.removeRankTag() ?: return@registerGameEvent
            val now = System.currentTimeMillis()
            if (inviter == lastKicker && now - lastKickTime < 30000) {
                Chat.sendCommand("p join $inviter")
                lastKicker = null
            }
        }

        scope.registerOnPartyChangeEvent(priority = 10) { inParty, isLeader, _, members ->
            if (inParty && isLeader) {
                kickList.removeIf { it !in members.keys && it !in pendingRejoin }
                pendingRejoin.removeIf { it in members.keys }
                lastKicker = null
            } else {
                kickList.clear()
                pendingRejoin.clear()
            }
        }

        scope.registerSendCommandEvent { command ->
            val cmd = command.lowercase().trim()
            if (cmd == "p warp" || cmd == "party warp" || cmd == "p w" || cmd == "party w") {
                if (Party.isLeader && PartySettings.toggleWarpCommand) {
                    executeWarpWithKicks()
                    return@registerSendCommandEvent false
                }
            }
            true
        }
    }
}
