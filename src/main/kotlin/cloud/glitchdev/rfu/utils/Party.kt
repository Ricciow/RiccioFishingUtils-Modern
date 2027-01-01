package cloud.glitchdev.rfu.utils

import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.chat.registerGameEvent
import cloud.glitchdev.rfu.events.managers.connection.registerDisconnectEvent
import cloud.glitchdev.rfu.events.managers.connection.registerLocationEvent
import cloud.glitchdev.rfu.events.managers.lifecycle.registerShutdownEvent
import cloud.glitchdev.rfu.events.managers.party.registerJoinRequestEvent
import cloud.glitchdev.rfu.events.managers.party.registerOnPartyChangeEvent
import cloud.glitchdev.rfu.events.managers.party.registerMyPartyChangedEvent
import cloud.glitchdev.rfu.events.managers.party.OnPartyChangeEventManager
import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.config.categories.PartySettings
import cloud.glitchdev.rfu.constants.chat.PartyJoinRequestMode
import cloud.glitchdev.rfu.constants.chat.RegexConstants.PLAYER_REGEX
import cloud.glitchdev.rfu.constants.text.TextColor
import cloud.glitchdev.rfu.constants.text.TextEffects
import cloud.glitchdev.rfu.constants.text.TextStyle
import cloud.glitchdev.rfu.events.AutoRegister
import cloud.glitchdev.rfu.events.RegisteredEvent
import cloud.glitchdev.rfu.events.managers.connection.HypixelModApiEvents.hypixelModAPI
import cloud.glitchdev.rfu.events.managers.party.PartyJoinedEventManager
import cloud.glitchdev.rfu.feature.partyfinder.poll.PartyPollManager
import cloud.glitchdev.rfu.model.party.FishingParty
import cloud.glitchdev.rfu.party.WarpKickManager
import cloud.glitchdev.rfu.utils.command.AbstractCommand
import cloud.glitchdev.rfu.utils.command.Command
import cloud.glitchdev.rfu.utils.dsl.removeRankTag
import cloud.glitchdev.rfu.utils.dsl.toExactRegex
import cloud.glitchdev.rfu.utils.network.PartyWebSocket
import com.mojang.brigadier.arguments.StringArgumentType
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource
import net.hypixel.modapi.packet.impl.clientbound.ClientboundPartyInfoPacket
import net.hypixel.modapi.packet.impl.serverbound.ServerboundPartyInfoPacket
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.chat.Style
import net.minecraft.network.chat.Component
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.jvm.optionals.getOrNull
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

@AutoRegister
object Party : RegisteredEvent {
    var inParty = false
    var isLeader = false
    var isAllInvite = false
    val members: MutableMap<String, ClientboundPartyInfoPacket.PartyRole> = mutableMapOf()
    var memberCount = 0
    val effectiveMemberCount: Int
        get() = if (inParty && isLeader) memberCount + WarpKickManager.pendingRejoinCount else memberCount
    var requestedUser: String? = null
    private val joinedCooldowns: MutableMap<String, Long> = mutableMapOf()
    private val pendingPFInvites: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private var wasInServer = false
    private val uuidToNameCache = mutableMapOf<UUID, String>()
    private val partyInfoCallbacks = mutableListOf<() -> Unit>()

    override fun register(scope: EventScope) {
        hypixelModAPI.createHandler(ClientboundPartyInfoPacket::class.java) { event ->
            Coroutines.launch {
                inParty = event.isInParty
                isLeader = event.leader.getOrNull()?.equals(mc.player?.uuid) ?: false
                memberCount = if (inParty) event.memberMap.size else 0

                members.clear()
                if (inParty) {
                    event.memberMap.forEach { uuid, member ->
                        getUsernameFromUUID(uuid)?.let { members[it] = member.role }
                    }
                }
                executePartyChange()

                val callbacks = partyInfoCallbacks.toList()
                partyInfoCallbacks.clear()
                callbacks.forEach { it() }
            }
        }

        scope.registerLocationEvent {
            if(!wasInServer) {
                wasInServer = true
                requestPartyInfo()
            }
        }

        scope.registerDisconnectEvent {
            wasInServer = false
            uuidToNameCache.clear()
        }

        scope.registerJoinRequestEvent { applicant ->
            val currentParty = PartyWebSocket.myParty
            if (currentParty != null && effectiveMemberCount >= currentParty.players.max) {
                return@registerJoinRequestEvent
            }
            when (PartySettings.joinRequestMode) {
                PartyJoinRequestMode.AUTO_ACCEPT -> sendPFInvite(applicant, preventDuplicate = true)
                PartyJoinRequestMode.PARTY_POLL -> PartyPollManager.enqueuePoll(applicant, isPartyFinder = true)
                PartyJoinRequestMode.MANUAL -> promptInvite(applicant)
            }
        }

        scope.registerGameEvent("""You have joined ($PLAYER_REGEX)'s? party!""".toExactRegex()) { _, _, _, matches ->
            val matchGroups = matches?.groupValues ?: return@registerGameEvent
            val username = matchGroups[1].removeRankTag()
            if (username == requestedUser) {
                val lastJoin = joinedCooldowns[username] ?: 0L
                val now = System.currentTimeMillis()
                if (now - lastJoin > 15 * 60 * 1000) {
                    PartyJoinedEventManager.runTasks()
                    joinedCooldowns[username] = now
                }
            }
            requestedUser = null
            requestPartyInfo()
        }

        scope.registerGameEvent("""($PLAYER_REGEX) joined the party\.""".toExactRegex()) { _, _, _, matches ->
            val matchGroups = matches?.groupValues ?: return@registerGameEvent
            val player = matchGroups[1].removeRankTag()

            if (pendingPFInvites.contains(player)) {
                val lastJoin = joinedCooldowns[player] ?: 0L
                val now = System.currentTimeMillis()
                if (now - lastJoin > 15 * 60 * 1000) {
                    PartyJoinedEventManager.runTasks()
                    joinedCooldowns[player] = now
                }
                pendingPFInvites.remove(player)
            }
            requestPartyInfo()
        }

        scope.registerGameEvent("""Party > ($PLAYER_REGEX): .*""".toExactRegex()) { _, _, _, matches ->
            val matchGroups = matches?.groupValues ?: return@registerGameEvent
            val username = matchGroups[1].removeRankTag()
            if (!members.containsKey(username)) {
                requestPartyInfo()
            }
        }

        scope.registerGameEvent(
            ("You left the party\\." +
                    "|You have been kicked from the party by $PLAYER_REGEX" +
                    "|The party was disbanded because the party leader disconnected\\." +
                    "|The party was disbanded because all invites expired and the party was empty\\." +
                    "|$PLAYER_REGEX has disbanded the party!" +
                    "|You're not in a party right now\\.")
                .toExactRegex()
        ) { _, _, _, _ ->
            requestPartyInfo()
        }

        scope.registerGameEvent("""Created a public party! Players can join with /party join .+""".toExactRegex()) { _, _, _, _ ->
            requestPartyInfo()
        }

        scope.registerGameEvent("""$PLAYER_REGEX invited $PLAYER_REGEX to the party! They have 60 seconds to accept.""".toExactRegex()) { _, _, _, _ ->
            if(!inParty) {
                requestPartyInfo()
            }
        }

        scope.registerGameEvent("""The party was transferred to ($PLAYER_REGEX) by ($PLAYER_REGEX)""".toExactRegex()) { _, _, _, _ ->
            requestPartyInfo()
        }

        scope.registerGameEvent("""The party was transferred to ($PLAYER_REGEX) because ($PLAYER_REGEX) left""".toExactRegex()) { _, _, _, _ ->
            requestPartyInfo()
        }

        scope.registerGameEvent(
            ("($PLAYER_REGEX) (?:has left the party\\." +
                    "|was removed from your party because they disconnected\\." +
                    "|has been removed from the party\\.)"
                    ).toExactRegex()
        ) { _, _, _, _ ->
            requestPartyInfo()
        }

        scope.registerGameEvent("$PLAYER_REGEX enabled All Invite".toExactRegex()) { _, _, _, _ ->
            isAllInvite = true
            executePartyChange()
        }

        scope.registerGameEvent("$PLAYER_REGEX disabled All Invite".toExactRegex()) { _, _, _, _ ->
            isAllInvite = false
            executePartyChange()
        }

        scope.registerOnPartyChangeEvent { _, _, _, _ ->
            syncPartyFinderListing()
        }

        scope.registerMyPartyChangedEvent { party ->
            if (party != null && inParty && !isLeader) {
                PartyWebSocket.deleteParty(User.getUsername())
            }
        }

        scope.registerShutdownEvent {
            if (PartyWebSocket.myParty != null) {
                PartyWebSocket.deleteParty(User.getUsername())
            }
        }
    }

    fun syncPartyFinderListing() {
        val currentParty: FishingParty = PartyWebSocket.myParty ?: return
        if (isLeader) {
            val updatedParty = currentParty.copy(
                players = currentParty.players.copy(current = effectiveMemberCount),
                profileId = User.profileId
            )
            PartyWebSocket.editParty(updatedParty)
        } else {
            PartyWebSocket.deleteParty(User.getUsername())
        }
    }

    private var lastRequestTime = 0L
    private var delayedRequestJob: kotlinx.coroutines.Job? = null

    fun requestPartyInfo(callback: (() -> Unit)? = null) {
        callback?.let { partyInfoCallbacks.add(it) }
        
        val now = System.currentTimeMillis()
        val elapsed = now - lastRequestTime
        
        if (elapsed >= 3000) {
            delayedRequestJob?.cancel()
            delayedRequestJob = null
            sendPartyInfoPacket()
        } else {
            if (delayedRequestJob == null) {
                delayedRequestJob = Coroutines.launch {
                    delay((3000 - elapsed).milliseconds)
                    delayedRequestJob = null
                    sendPartyInfoPacket()
                }
            }
        }
    }

    private fun sendPartyInfoPacket() {
        lastRequestTime = System.currentTimeMillis()
        Coroutines.launch {
            hypixelModAPI.sendPacket(ServerboundPartyInfoPacket())
        }
    }

    private fun getUsernameFromUUID(uuid: UUID): String? {
        uuidToNameCache[uuid]?.let { return it }
        
        val localName = mc.connection?.getPlayerInfo(uuid)?.profile?.name
        if (localName != null) {
            uuidToNameCache[uuid] = localName
            return localName
        }

        try {
            val profile = mc.services().sessionService.fetchProfile(uuid, false)
            val name = profile?.profile?.name
            if (name != null) {
                uuidToNameCache[uuid] = name
                return name
            }
        } catch (e: Exception) {
            RFULogger.error("Error fetching profile for UUID $uuid: ${e.message}")
        }
        return null
    }

    fun promptInvite(username: String) {
        val text = Component.literal("${TextColor.CYAN}${TextEffects.STRIKE}-----------------------------------------------------\n")
        text.append(
            TextUtils.rfupfLiteral(
            "$username ${TextColor.GOLD}would like to join your party!", TextStyle(
                TextColor.YELLOW,
                TextEffects.BOLD
                )
            ).withStyle(
                Style.EMPTY
                    .withHoverEvent(HoverEvent.ShowText(Component.literal("/pv $username")))
                    .withClickEvent(ClickEvent.RunCommand("pv $username"))
            )
        )
        text.append(
            Component.literal("\n${TextColor.LIGHT_GREEN}${TextEffects.BOLD}[Accept]")
                .setStyle(
                    Style.EMPTY
                        .withClickEvent(ClickEvent.RunCommand("rfusendinvite $username"))
                        .withHoverEvent(HoverEvent.ShowText(Component.literal("/party $username")))
                )
        )
        if (inParty && isLeader && memberCount > 1) {
            text.append(
                Component.literal("  ${TextColor.AQUAMARINE}${TextEffects.BOLD}[Poll]")
                    .setStyle(
                        Style.EMPTY
                            .withClickEvent(ClickEvent.RunCommand("/rfupoll pf $username"))
                            .withHoverEvent(HoverEvent.ShowText(Component.literal("Start a party poll to invite $username")))
                    )
            )
        }
        text.append(
            Component.literal("  ${TextColor.LIGHT_RED}${TextEffects.BOLD}[Deny]")
                .setStyle(
                    Style.EMPTY
                        .withHoverEvent(HoverEvent.ShowText(Component.literal("This does nothing :dog:")))
                )
        )
        text.append(
            Component.literal("  ${TextColor.RED}${TextEffects.BOLD}[Ignore]")
                .setStyle(
                    Style.EMPTY
                        .withClickEvent(ClickEvent.RunCommand("/rfuignore add $username"))
                        .withHoverEvent(HoverEvent.ShowText(Component.literal("Click to add $username to /rfuignore")))
                )
        )
        text.append(
            Component.literal("\n${TextColor.CYAN}${TextEffects.STRIKE}-----------------------------------------------------")
        )
        Chat.sendMessage(text as Component)
    }

    private var wasInParty: Boolean = false
    private var wasLeader: Boolean = false
    private var wasAllInvite: Boolean = false
    private var wasMemberCount: Int = 0
    private val oldMembers: MutableMap<String, ClientboundPartyInfoPacket.PartyRole> = mutableMapOf()

    private fun executePartyChange() {
        if (inParty != wasInParty ||
            wasLeader != isLeader ||
            wasAllInvite != isAllInvite ||
            wasMemberCount != memberCount ||
            oldMembers != members
        ) {
            OnPartyChangeEventManager.runTasks(inParty, isLeader, isAllInvite, members)
        }

        wasInParty = inParty
        wasLeader = isLeader
        wasMemberCount = memberCount
        oldMembers.clear()
        oldMembers.putAll(members)
    }

    fun sendPFInvite(username: String, preventDuplicate: Boolean = false) {
        val firstInvite = pendingPFInvites.add(username)
        if (preventDuplicate && !firstInvite) return
        Chat.sendCommand("party $username")
        Coroutines.launch {
            delay(60_000.milliseconds)
            pendingPFInvites.remove(username)
        }
    }

    @Command
    object acceptPlayerPartyCommand : AbstractCommand("rfusendinvite") {
        override val description: String = "Sends an invite + some other party finder back-end stuff"

        override fun build(builder: LiteralArgumentBuilder<FabricClientCommandSource>) {
            builder.then(
                arg("username", StringArgumentType.string())
                    .executes { context ->
                        val username = StringArgumentType.getString(context, "username")
                        sendPFInvite(username)
                        1
                    }
            )
        }
    }
}
