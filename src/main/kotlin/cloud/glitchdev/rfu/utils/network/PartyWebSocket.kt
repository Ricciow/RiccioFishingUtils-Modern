package cloud.glitchdev.rfu.utils.network

import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.chat.registerAllowGameEvent
import cloud.glitchdev.rfu.events.managers.connection.registerConnectionStatusChangedEvent
import cloud.glitchdev.rfu.events.managers.ui.registerErrorMessageEvent
import cloud.glitchdev.rfu.events.managers.party.InfoMessageEventManager
import cloud.glitchdev.rfu.events.managers.party.JoinRequestEventManager
import cloud.glitchdev.rfu.events.managers.party.MyPartyChangedEventManager
import cloud.glitchdev.rfu.config.categories.BackendSettings
import cloud.glitchdev.rfu.RiccioFishingUtils.API_URL
import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.config.categories.DevSettings
import cloud.glitchdev.rfu.constants.chat.RegexConstants.PLAYER_REGEX
import cloud.glitchdev.rfu.events.AutoRegister
import cloud.glitchdev.rfu.events.RegisteredEvent
import cloud.glitchdev.rfu.party.PartyFinderManager
import cloud.glitchdev.rfu.model.network.WebSocketEvent
import cloud.glitchdev.rfu.model.network.WebSocketEventType
import cloud.glitchdev.rfu.model.party.FishingParty
import cloud.glitchdev.rfu.model.party.JoinPartyNotification
import cloud.glitchdev.rfu.model.party.JoinPartyRequest
import cloud.glitchdev.rfu.utils.RFULogger
import cloud.glitchdev.rfu.utils.User
import cloud.glitchdev.rfu.utils.Chat
import cloud.glitchdev.rfu.utils.TextUtils
import cloud.glitchdev.rfu.utils.Party
import cloud.glitchdev.rfu.utils.World
import cloud.glitchdev.rfu.utils.Coroutines
import cloud.glitchdev.rfu.constants.text.TextColor
import cloud.glitchdev.rfu.constants.text.TextEffects
import cloud.glitchdev.rfu.constants.text.TextStyle
import cloud.glitchdev.rfu.data.party.PartyPresetsManager
import cloud.glitchdev.rfu.utils.dsl.isIgnored
import cloud.glitchdev.rfu.utils.dsl.removeRankTag
import cloud.glitchdev.rfu.utils.dsl.toExactRegex
import cloud.glitchdev.rfu.utils.dsl.withoutObfuscation
import cloud.glitchdev.rfu.feature.partyfinder.PartyRequeueAlert
import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

import cloud.glitchdev.rfu.model.party.PlayerRequisitesRequest
import cloud.glitchdev.rfu.model.party.PlayerRequisitesResult
import cloud.glitchdev.rfu.party.PartyRequirementsManager
import kotlin.time.Duration.Companion.hours

@AutoRegister
object PartyWebSocket : RegisteredEvent {
    private val gson = Gson()
    private var lastSubmitTime = 0L

    var lastParty: FishingParty? = null
        private set

    var myParty: FishingParty? = null
        private set(value) {
            field = value
            if (value != null) {
                lastParty = value.deepCopy()
            }
            MyPartyChangedEventManager.runTasks(value)
        }

    private var lastJoinTarget: String? = null
    private var lastJoinTime: Instant? = null
    private var pendingJoinJob: Job? = null
    private var pendingJoinHasError = false
    private var pendingRequeue = false

    override fun register(scope: EventScope) {
        RFULogger.dev("Registering PartyWebSocket")

        scope.registerConnectionStatusChangedEvent { connected ->
            if (!connected) {
                pendingRequeue = false
                if (myParty != null) {
                    PartyRequeueAlert.sendPartyDequeuedMessage("Connection lost")
                    myParty = null
                }
            }
        }

        scope.registerErrorMessageEvent { message, origin ->
            if (origin == "/app/party/join" || origin.endsWith("/party/join")) {
                pendingJoinHasError = true
                pendingJoinJob?.cancel()
                lastJoinTarget = null
                lastJoinTime = null
                Party.requestedUser = null
            } else if ((origin == "/app/party/publish" || origin.endsWith("/party/publish")) && pendingRequeue) {
                pendingRequeue = false
                Chat.sendMessage(
                    TextUtils.rfupfLiteral(
                        PartyRequirementsManager.formatServerErrorMessage(message),
                        TextColor.LIGHT_RED
                    )
                )
            }
        }

        scope.registerAllowGameEvent("""-----------------------------------------------------\n($PLAYER_REGEX) has invited you to join their party!\nYou have 60 seconds to accept\. Click here to join!\n-----------------------------------------------------""".toExactRegex()) { _, _, _, matches ->
            val inviter = matches?.groupValues?.getOrNull(1)?.removeRankTag() ?: return@registerAllowGameEvent true
            if (inviter.isIgnored()) return@registerAllowGameEvent false
            val now = Clock.System.now()

            if (inviter == lastJoinTarget && now - lastJoinTime!! < 30.seconds) {
                if (Party.inParty) {
                    Chat.sendCommand("p leave")
                }
                Chat.sendCommand("p join $inviter")
                lastJoinTarget = null
                return@registerAllowGameEvent false
            }

            true
        }

        val listCallback: (String) -> Unit = { msg ->
            try {
                val type = object : TypeToken<WebSocketEvent<List<FishingParty>>>() {}.type
                val event = gson.fromJson<WebSocketEvent<List<FishingParty>>>(msg, type)
                
                if (event.type == WebSocketEventType.SYNC) {
                    val newParties = event.data ?: emptyList()
                    newParties.forEach { it.normalizeListing() }
                    myParty = newParties.find { it.user == User.getUsername() }
                    PartyFinderManager.handleSync(newParties)
                }
            } catch (e: Exception) {
                RFULogger.error("Error parsing party list sync: ", e)
            }
        }

        val updateCallback: (String) -> Unit = { msg ->
            try {
                val type = object : TypeToken<WebSocketEvent<FishingParty>>() {}.type
                val event = gson.fromJson<WebSocketEvent<FishingParty>>(msg, type)
                
                when (event.type) {
                    WebSocketEventType.CREATED, WebSocketEventType.UPDATED -> {
                        event.data?.let { updatedParty ->
                            updatedParty.normalizeListing()
                            if (updatedParty.user == User.getUsername()) {
                                myParty = updatedParty
                                if (event.type == WebSocketEventType.CREATED && pendingRequeue) {
                                    pendingRequeue = false
                                    Chat.sendMessage(TextUtils.rfupfLiteral("Party requeued!", TextColor.LIGHT_GREEN))
                                }
                            }
                            if (event.type == WebSocketEventType.CREATED) {
                                PartyFinderManager.handleCreated(updatedParty)
                            } else {
                                PartyFinderManager.handleUpdate(updatedParty)
                            }
                        }
                    }
                    WebSocketEventType.DELETED -> {
                        event.id?.let { user ->
                            if (user == User.getUsername()) {
                                if (myParty != null) {
                                    myParty?.let { lastParty = it.deepCopy() }
                                    PartyRequeueAlert.sendPartyDequeuedMessage()
                                }
                                myParty = null
                            }
                            PartyFinderManager.handleDelete(user)
                        }
                    }
                    else -> {}
                }
            } catch (e: Exception) {
                RFULogger.error("Error parsing party update: ", e)
            }
        }

        val joinRequestCallback: (String) -> Unit = { msg ->
            try {
                val notification = gson.fromJson(msg, JoinPartyNotification::class.java)
                JoinRequestEventManager.runTasks(notification.applicant)
            } catch (e: Exception) {
                RFULogger.error("Error parsing join request notification: ", e)
            }
        }

        val requisitesCallback: (String) -> Unit = { msg ->
            try {
                val type = object : TypeToken<WebSocketEvent<PlayerRequisitesResult>>() {}.type
                val event = gson.fromJson<WebSocketEvent<PlayerRequisitesResult>>(msg, type)
                val result = event.data
                if (event.type == WebSocketEventType.SYNC && result != null) {
                    mc.execute {
                        if (result.canApplyTo(User.profileId)) {
                            PartyRequirementsManager.updatePlayerRequisites(result, result.profileId)
                        }
                    }
                }
            } catch (e: Exception) {
                RFULogger.error("Error parsing player requisites sync: ", e)
            }
        }

        val infoCallback: (String) -> Unit = { msg ->
            try {
                val payload = gson.fromJson(msg, JsonObject::class.java)
                val message = payload?.get("message")
                val isWarning = payload?.get("isWarning")
                if (message != null && message.isJsonPrimitive && message.asJsonPrimitive.isString &&
                    (isWarning == null || (isWarning.isJsonPrimitive && isWarning.asJsonPrimitive.isBoolean))) {
                    message.asString.takeIf { it.isNotBlank() }?.let {
                        InfoMessageEventManager.runTasks(it, isWarning?.asBoolean ?: false)
                    }
                }
            } catch (e: Exception) {
                RFULogger.error("Error parsing party info message: ", e)
            }
        }

        WebSocketClient.subscribe("/topic/parties", updateCallback)
        WebSocketClient.subscribe("/app/topic/parties", listCallback)
        WebSocketClient.subscribe("/user/queue/parties", listCallback)
        WebSocketClient.subscribe("/user/queue/join-requests", joinRequestCallback)
        WebSocketClient.subscribe("/user/queue/party/requisites", requisitesCallback)
        WebSocketClient.subscribe("/topic/party/info", infoCallback)
    }

    private fun FishingParty.normalizeListing() {
        removeLootingRequirement()
        title = title.withoutObfuscation()
        description = description.withoutObfuscation()
    }

    fun requestPlayerRequisites(profileId: String? = User.profileId, force: Boolean = false) {
        if (!force) {
            val cachedProfile = PartyRequirementsManager.cachedProfileId
            val lastFetch = PartyRequirementsManager.lastRequisitesFetchTime
            if (profileId == cachedProfile && lastFetch != null && (Clock.System.now() - lastFetch) < 1.hours) {
                return
            }
        }
        if (profileId != PartyRequirementsManager.cachedProfileId) {
            PartyRequirementsManager.clearPlayerRequisites()
        }
        WebSocketClient.send("/app/party/requisites", PlayerRequisitesRequest(profileId))
    }

    fun syncParties() {
        WebSocketClient.send("/app/party/sync", "")
    }

    fun requestRules(callback: (String?) -> Unit) {
        val url = "$API_URL/party/rules"
        Network.getRequest(url, cache = CachePolicy.Persistent()) { response ->
            val rules = try {
                if (response.isSuccessful() && response.body != null) {
                    gson.fromJson(response.body, JsonObject::class.java)?.get("rules")
                        ?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString
                } else null
            } catch (e: Exception) {
                RFULogger.error("Error parsing Party Finder rules: ", e)
                Network.clearCache(url)
                null
            }
            mc.execute { callback(rules) }
        }
    }

    fun getPreviousParty(): FishingParty? {
        return lastParty?.deepCopy() ?: run {
            val entry = PartyPresetsManager.getEntry()
            entry.lastPartyState?.let { state ->
                val blank = FishingParty.blankParty()
                state.applyTo(blank)
                blank
            }
        }
    }

    private fun publishParty(party: FishingParty) {
        party.normalizeListing()
        party.profileId = User.profileId
        lastParty = party.deepCopy()
        WebSocketClient.send("/app/party/publish", party.copy(level = party.level.coerceAtMost(50), overflow = party.requiredOverflow()))
    }

    fun editParty(party: FishingParty) {
        party.normalizeListing()
        party.profileId = User.profileId
        lastParty = party.deepCopy()
        WebSocketClient.send("/app/party/edit", party.copy(level = party.level.coerceAtMost(50), overflow = party.requiredOverflow()))
    }

    fun submitParty(
        party: FishingParty,
        onError: (String) -> Unit,
        isRequeue: Boolean = false,
        onSubmitted: () -> Unit = {}
    ) {
        val submitListing = {
            if (Party.inParty && !Party.isLeader) {
                pendingRequeue = false
                onError("You must be the party leader to do this!")
            } else {
                pendingRequeue = isRequeue
                party.players.current = if (Party.inParty) maxOf(Party.effectiveMemberCount, 1) else 1
                if (myParty == null) {
                    publishParty(party)
                } else {
                    editParty(party)
                }
                onSubmitted()
            }
        }

        if (!World.isConnectedToHypixel && DevSettings.devMode && DevSettings.isInSkyblock) {
            submitListing()
        } else {
            Party.requestPartyInfo(submitListing)
        }
    }

    fun requeueParty() {
        if (!BackendSettings.backendAccepted) {
            Chat.sendMessage(TextUtils.backendAcceptMessage())
            return
        }

        if (!World.isInSkyblock) {
            Chat.sendMessage(
                TextUtils.rfuLiteral(
                    "Must be in skyblock to use this feature!",
                    TextStyle(TextColor.LIGHT_RED, TextEffects.UNDERLINE)
                )
            )
            return
        }

        if (World.isOnAlpha) {
            Chat.sendMessage(
                TextUtils.rfuLiteral(
                    "Party Finder is disabled on the Alpha network!",
                    TextStyle(TextColor.LIGHT_RED, TextEffects.UNDERLINE)
                )
            )
            return
        }

        if (!WebSocketClient.isConnected) {
            Chat.sendMessage(TextUtils.rfupfLiteral("Not connected to RFU Backend!", TextColor.LIGHT_RED))
            return
        }

        if (myParty != null) {
            Chat.sendMessage(TextUtils.rfupfLiteral("You already have an active party listing!", TextColor.LIGHT_RED))
            return
        }

        val party = getPreviousParty()

        if (party == null) {
            Chat.sendMessage(TextUtils.rfupfLiteral("No previous party to requeue!", TextColor.LIGHT_RED))
            return
        }

        party.profileId = User.profileId
        party.user = User.getUsername()

        val validation = PartyRequirementsManager.canCreateParty(party)
        if (!validation.isSuccess && !PartyRequirementsManager.shouldDeferValidationToServer(validation)) {
            Chat.sendMessage(TextUtils.rfupfLiteral(validation.getErrorMessage(), TextColor.LIGHT_RED))
            return
        }

        val now = System.currentTimeMillis()
        val elapsed = now - lastSubmitTime
        if (elapsed < 5000L) {
            val secondsLeft = ((5000L - elapsed) / 1000L) + 1
            Chat.sendMessage(TextUtils.rfupfLiteral("Please wait ${secondsLeft}s before trying again!", TextColor.LIGHT_RED))
            return
        }

        submitParty(party, onError = { message ->
            Chat.sendMessage(TextUtils.rfupfLiteral(message, TextColor.LIGHT_RED))
        }, isRequeue = true) {
            lastSubmitTime = System.currentTimeMillis()
        }
    }

    fun deleteParty(user: String) {
        WebSocketClient.send("/app/party/delete", gson.toJson(user))
        if (user == User.getUsername()) {
            if (myParty != null) {
                myParty?.let { lastParty = it.deepCopy() }
                PartyRequeueAlert.sendPartyDequeuedMessage()
            }
            myParty = null
        }
    }

    fun joinParty(targetUser: String, profileId: String? = User.profileId) {
        lastJoinTarget = targetUser
        lastJoinTime = Clock.System.now()
        Party.requestedUser = targetUser
        pendingJoinHasError = false
        
        WebSocketClient.send("/app/party/join", JoinPartyRequest(targetUser, profileId))
        
        pendingJoinJob?.cancel()
        pendingJoinJob = Coroutines.launch {
            delay(500)
            if (!pendingJoinHasError) {
                Chat.sendMessage(TextUtils.rfupfLiteral("Sent a join request to $targetUser", TextColor.YELLOW))
            }
        }
    }

    fun reportParty(user: String) {
        WebSocketClient.send("/app/party/report", gson.toJson(user))
    }
}

