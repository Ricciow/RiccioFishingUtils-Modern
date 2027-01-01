package cloud.glitchdev.rfu.utils.network

import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.connection.registerDisconnectEvent
import cloud.glitchdev.rfu.events.managers.connection.registerHelloEvent
import cloud.glitchdev.rfu.events.managers.connection.registerJoinEvent
import cloud.glitchdev.rfu.events.managers.connection.registerLocationEvent
import cloud.glitchdev.rfu.events.managers.lifecycle.registerShutdownEvent
import cloud.glitchdev.rfu.events.managers.lifecycle.registerTickEvent
import cloud.glitchdev.rfu.events.managers.player.registerAfkStatusChangedEvent
import cloud.glitchdev.rfu.RiccioFishingUtils
import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.RiccioFishingUtils.API_URL
import cloud.glitchdev.rfu.RiccioFishingUtils.RFU_VERSION
import cloud.glitchdev.rfu.constants.text.TextStyle
import cloud.glitchdev.rfu.events.AutoRegister
import cloud.glitchdev.rfu.events.RegisteredEvent
import cloud.glitchdev.rfu.utils.command.Command
import cloud.glitchdev.rfu.utils.RFULogger
import cloud.glitchdev.rfu.utils.TextUtils
import cloud.glitchdev.rfu.utils.User
import cloud.glitchdev.rfu.utils.Coroutines
import cloud.glitchdev.rfu.config.categories.BackendSettings
import cloud.glitchdev.rfu.utils.World
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.chat.Component
import cloud.glitchdev.rfu.constants.text.TextColor.*
import cloud.glitchdev.rfu.constants.text.TextEffects.*
import cloud.glitchdev.rfu.utils.Chat
import cloud.glitchdev.rfu.utils.command.AbstractCommand
import com.google.gson.JsonParser
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource
import java.io.ByteArrayInputStream
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Instant
import java.util.Base64
import java.util.UUID
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource

@AutoRegister
object Network : RegisteredEvent {
    class Response(
        val statusCode: Int?,
        val body: String?,
        val etag: String? = null,
        val fromCache: Boolean = false
    ) {
        constructor(response: HttpResponse<String>?) : this(
            response?.statusCode(),
            response?.body(),
            response?.headers()?.firstValue("ETag")?.orElse(null)?.takeIf { it.isNotBlank() }
        )

        fun isSuccessful(): Boolean {
            return (statusCode != null && statusCode in 200..299) || (isNotModified() && fromCache)
        }

        fun isNotModified(): Boolean {
            return statusCode == 304
        }
    }

    @Volatile
    internal var token: String? = null
        private set
    private var expiresAt : Long? = null
    private val client = HttpClient.newHttpClient()
    private val USER_AGENT = "Java-http-client/${System.getProperty("java.version")} rfu:${RFU_VERSION.friendlyString}"
    private var disconnectJob: Job? = null
    private var reconnectFeedbackJob: Job? = null
    private val authenticating = AtomicBoolean(false)
    private val isAuthenticating: Boolean
        get() = authenticating.get()
    @Volatile
    var authenticationStatus: String? = null
        private set

    override fun register(scope: EventScope) {
        var nextBackendPrompt: TimeMark? = null

        scope.registerJoinEvent { _ ->
            if (World.isOnHypixel) {
                cancelDisconnect()
                if (!isAuthenticating) {
                    authenticateUser()
                }
            }
        }

        scope.registerHelloEvent { _ ->
            if (World.isOnHypixel) {
                cancelDisconnect()
                if (!isAuthenticating) {
                    authenticateUser()
                }
            }
        }

        scope.registerDisconnectEvent {
            nextBackendPrompt = null
            scheduleDisconnect()
        }

        scope.registerLocationEvent {
            if (!World.isInSkyblock || BackendSettings.decisionMade) {
                nextBackendPrompt = null
            } else if (nextBackendPrompt == null) {
                nextBackendPrompt = TimeSource.Monotonic.markNow() + 10.seconds
            }
            if (!World.isOnHypixel) {
                scheduleDisconnect()
            }
        }

        scope.registerTickEvent(interval = 20L) { client ->
            if (BackendSettings.decisionMade) {
                nextBackendPrompt = null
            } else if (client.player != null && nextBackendPrompt?.hasPassedNow() == true) {
                nextBackendPrompt = TimeSource.Monotonic.markNow() + 30.minutes
                sendAcknowledgementMessage()
            }
        }

        scope.registerShutdownEvent {
            cancelDisconnect()
            WebSocketClient.disconnect()
        }

        scope.registerAfkStatusChangedEvent { isAfk ->
            if (isAfk) {
                if (WebSocketClient.isConnected) {
                    WebSocketClient.disconnect("AFK")
                }
            } else {
                if (!WebSocketClient.isConnected) {
                    authenticateUser()
                }
            }
        }
    }

    private fun cancelDisconnect() {
        disconnectJob?.cancel()
        disconnectJob = null
    }

    private fun scheduleDisconnect() {
        if (disconnectJob != null) return
        disconnectJob = Coroutines.launch {
            delay(30_000.milliseconds)
            mc.execute {
                if (!World.isOnHypixel) {
                    WebSocketClient.disconnect()
                }
                disconnectJob = null
            }
        }
    }

    private fun decodeResponseBody(res: HttpResponse<ByteArray>): String {
        val bytes = res.body() ?: return ""
        val encoding = res.headers().firstValue("Content-Encoding").orElse("")
        return if (encoding.equals("gzip", ignoreCase = true)) {
            GZIPInputStream(ByteArrayInputStream(bytes)).bufferedReader(Charsets.UTF_8).use { it.readText() }
        } else {
            String(bytes, Charsets.UTF_8)
        }
    }

    fun clearCache(url: String) {
        HttpEtagCache.clearPersistent(url)
    }

    private fun readCachedEntry(url: String, cache: CachePolicy): HttpEtagCache.Entry? = when (cache) {
        CachePolicy.None -> null
        is CachePolicy.Memory -> HttpEtagCache.getMemory(url)
            ?.takeIf { !cache.storeBody || it.body != null }
        is CachePolicy.Persistent -> HttpEtagCache.readPersistent(url, variant = cache.variant)
            ?.takeIf { !cache.storeBody || it.body != null }
    }

    private fun writeCachedEntry(url: String, cache: CachePolicy, etag: String, body: String?) {
        when (cache) {
            CachePolicy.None -> Unit
            is CachePolicy.Memory -> HttpEtagCache.putMemory(url, etag, if (cache.storeBody) body else null)
            is CachePolicy.Persistent -> HttpEtagCache.writePersistent(
                url = url,
                etag = etag,
                body = if (cache.storeBody) body else null,
                variant = cache.variant
            )
        }
    }

    fun getRequest(
        url: String,
        useToken: Boolean = false,
        cache: CachePolicy = CachePolicy.None,
        callback: (Response) -> Unit
    ) {
        if (cache is CachePolicy.Persistent && !HttpEtagCache.isPersistentLoaded()) {
            Coroutines.launch(Dispatchers.IO) {
                executeGetRequest(url, useToken, cache, callback)
            }
            return
        }
        executeGetRequest(url, useToken, cache, callback)
    }

    private fun executeGetRequest(
        url: String,
        useToken: Boolean,
        cache: CachePolicy,
        callback: (Response) -> Unit
    ) {
        try {
            val cached = readCachedEntry(url, cache)
            val requestBuilder = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .header("User-Agent", USER_AGENT)
                .header("Accept-Encoding", "gzip")
                .GET()

            if (useToken) {
                requestBuilder.header("Authorization", "Bearer $token")
            }

            if (cached != null) {
                requestBuilder.header("If-None-Match", cached.etag)
            }

            val request = requestBuilder.build()

            client.sendAsync(request, HttpResponse.BodyHandlers.ofByteArray())
                .handle { res, ex ->
                    if (ex != null || res == null) {
                        callback(Response(null, null))
                    } else {
                        val responseEtag = res.headers().firstValue("ETag").orElse(null)?.takeIf { it.isNotBlank() }
                        if (res.statusCode() == 304) {
                            if (cached != null) {
                                val effectiveEtag = responseEtag ?: cached.etag
                                if (effectiveEtag != cached.etag) {
                                    writeCachedEntry(url, cache, effectiveEtag, cached.body)
                                }
                                callback(Response(304, cached.body, effectiveEtag, fromCache = true))
                            } else {
                                callback(Response(304, null, responseEtag, fromCache = false))
                            }
                        } else {
                            val decoded = runCatching { decodeResponseBody(res) }.getOrNull()
                            if (res.statusCode() in 200..299 && responseEtag != null && decoded != null) {
                                writeCachedEntry(url, cache, responseEtag, decoded)
                            }
                            callback(Response(res.statusCode(), decoded, responseEtag, fromCache = false))
                        }
                    }
                }
        }
        catch (e : Exception) {
            RFULogger.error("Error while sending GET request", e)
            callback(Response(null, null))
        }
    }

    fun postRequest(url : String, useToken : Boolean = false, body: HttpRequest.BodyPublisher = HttpRequest.BodyPublishers.noBody(), callback: (Response) -> Unit) {
        try {
            val requestBuilder = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .POST(body)
                .header("Content-Type", "Application/Json")
                .header("User-Agent", USER_AGENT)

            if(useToken) {
                requestBuilder.header("Authorization", "Bearer $token")
            }

            val request = requestBuilder.build()

            client.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .handle { res, ex ->
                    if (ex != null) {
                        callback(Response(null))
                    } else {
                        callback(Response(res))
                    }
                }
        }
        catch (e : Exception) {
            RFULogger.error("Error while sending POST request", e)
            callback(Response(null))
        }
    }

    fun putRequest(url : String, useToken : Boolean = false, body: HttpRequest.BodyPublisher = HttpRequest.BodyPublishers.noBody(), callback: (Response) -> Unit) {
        try {
            val requestBuilder = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .PUT(body)
                .header("Content-Type", "Application/Json")
                .header("User-Agent", USER_AGENT)

            if(useToken) {
                requestBuilder.header("Authorization", "Bearer $token")
            }

            val request = requestBuilder.build()

            client.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .handle { res, ex ->
                    if (ex != null) {
                        callback(Response(null))
                    } else {
                        callback(Response(res))
                    }
                }
        }
        catch (e : Exception) {
            RFULogger.error("Error while sending PUT request", e)
            callback(Response(null))
        }
    }

    fun deleteRequest(url : String, useToken : Boolean = false, callback: (Response) -> Unit) {
        try {
            val requestBuilder = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .DELETE()
                .header("Content-Type", "Application/Json")
                .header("User-Agent", USER_AGENT)

            if(useToken) {
                requestBuilder.header("Authorization", "Bearer $token")
            }

            val request = requestBuilder.build()

            client.sendAsync(request, HttpResponse.BodyHandlers.ofString())
                .handle { res, ex ->
                    if (ex != null) {
                        callback(Response(null))
                    } else {
                        callback(Response(res))
                    }
                }
        }
        catch (e : Exception) {
            RFULogger.error("Error while sending DELETE request", e)
            callback(Response(null))
        }
    }

    fun isTokenExpired(): Boolean {
        try {
            if(token == null) return true
            val parts = token!!.split(".")
            if (parts.size != 3) return true

            if(expiresAt == null) {
                val payload = parts[1]
                val decoder = Base64.getUrlDecoder()
                val decodedJson = String(decoder.decode(payload))

                val jsonObject = JsonParser.parseString(decodedJson).asJsonObject

                if (jsonObject.has("exp")) {
                    expiresAt = jsonObject["exp"].asLong
                }
                else {
                    return true
                }
            }

            val currentTimestamp = Instant.now().epochSecond
            return currentTimestamp > (expiresAt!! - 10)
        } catch (e: Exception) {
            RFULogger.error("Error while checking token validity", e)
            return true
        }
    }

    /**
     * Authenticates through mojang's session server
     * and rfu back-end if the token has expired or is invalid
     */
    fun authenticateUser(onFailure: (() -> Unit)? = null) {
        RFULogger.dev("Authenticating user...")

        if (!BackendSettings.decisionMade) return
        if (!BackendSettings.backendAccepted) {
            RFULogger.warn("Backend not accepted")
            WebSocketClient.disconnect()
            return
        }

        if (!World.isOnHypixel) return
        if (!authenticating.compareAndSet(false, true)) return

        authenticationStatus = "${YELLOW}Authenticating with the RFU back-end..."
        if (isTokenExpired()) {
            val session = mc.user
            val profileId = session.profileId
            val accessToken = session.accessToken
            val username = User.getUsername()
            val serverId = UUID.randomUUID().toString().replace("-", "")
            val sessionService = mc.services().sessionService

            Coroutines.launch(Dispatchers.IO) {
                try {
                    sessionService.joinServer(
                        profileId,
                        accessToken,
                        serverId
                    )

                    postRequest("${API_URL}/auth/login?user=$username&server=$serverId") { response ->
                        if (response.isSuccessful()) {
                            authenticationStatus = null
                            token = response.body
                            expiresAt = null
                            authenticating.set(false)
                            if (World.isOnHypixel) {
                                WebSocketClient.connect(token!!)
                                RFULogger.dev("Token Renewed")
                            }
                        } else {
                            authenticationStatus = if (response.statusCode == null) {
                                "${LIGHT_RED}Could not reach the RFU auth server. Try /rfubackend reconnect."
                            } else {
                                "${LIGHT_RED}RFU auth failed (HTTP ${response.statusCode}). Try /rfubackend reconnect."
                            }
                            authenticating.set(false)
                            RFULogger.warn("Failed to log into RFU Back-end\n${response.body}")
                            if (World.isOnHypixel) onFailure?.invoke()
                        }
                    }
                } catch (e: Exception) {
                    authenticationStatus = "${LIGHT_RED}Failed to login onto RFU Back-end. Try restarting Minecraft."
                    authenticating.set(false)
                    RFULogger.error("Verification failed: ${e.message}")
                    if (World.isOnHypixel) onFailure?.invoke()
                }
            }
        } else {
            authenticationStatus = null
            authenticating.set(false)
            if (World.isOnHypixel) {
                RFULogger.dev("Renewing Token")
                WebSocketClient.connect(token!!)
            } else {
                RFULogger.debug("Not on hypixel, not renewing")
            }
        }
    }

    fun reauthenticate() {
        WebSocketClient.disconnect()
        token = null
        expiresAt = null
        authenticateUser()
    }

    private fun reconnectWithFeedback() {
        Chat.sendMessage(TextUtils.rfuLiteral("Retrying the RFU back-end connection...", TextStyle(YELLOW)))
        reauthenticate()
        reconnectFeedbackJob = Coroutines.launch {
            repeat(120) {
                val authenticating = isAuthenticating
                val authStatus = authenticationStatus
                val connectionIssue = WebSocketClient.lastConnectionIssue
                val result = when {
                    !BackendSettings.backendAccepted -> "Reconnect cancelled: the back-end connection was disabled." to YELLOW
                    !World.isOnHypixel -> "Reconnect cancelled: you left Hypixel." to YELLOW
                    WebSocketClient.isConnected -> "RFU back-end connection restored!" to LIGHT_GREEN
                    !authenticating && authStatus != null -> "Reconnect failed: $authStatus" to LIGHT_RED
                    connectionIssue != null -> "Reconnect failed: $connectionIssue\n${WebSocketClient.connectionStatus}" to LIGHT_RED
                    else -> null
                }
                if (result != null) {
                    Chat.sendMessage(TextUtils.rfuLiteral(result.first, TextStyle(result.second)))
                    return@launch
                }
                delay(250.milliseconds)
            }
            Chat.sendMessage(TextUtils.rfuLiteral(
                "RFU is still disconnected after 30 seconds. ${WebSocketClient.connectionStatus}\nCheck latest.log for details.",
                TextStyle(YELLOW)
            ))
        }
    }

    private fun sendAcknowledgementMessage() {
        val message = TextUtils.rfuLiteral("Enable RFU online features?", TextStyle(AQUAMARINE, BOLD))
        message.append(Component.literal(
            "\n ${YELLOW}Enable to connect to RFU for Party Finder, dye updates and announcements."
        ))

        fun policyLink(label: String, path: String) = Component.literal("${YELLOW}${BOLD}[$label]")
            .withStyle {
                it.withClickEvent(ClickEvent.OpenUrl(URI.create("https://rfu.ricciow.dev/$path")))
                    .withHoverEvent(HoverEvent.ShowText(Component.literal("Open $label")))
            }

        val accept = Component.literal("$LIGHT_GREEN$BOLD[Agree & Enable]")
            .withStyle {
                it.withClickEvent(ClickEvent.RunCommand("/rfubackend accept"))
                    .withHoverEvent(HoverEvent.ShowText(Component.literal("Agree to the RFU Terms of Service and Enable online features")))
            }

        val deny = Component.literal("$LIGHT_RED$BOLD[Keep Disabled]")
            .withStyle {
                it.withClickEvent(ClickEvent.RunCommand("/rfubackend deny"))
                    .withHoverEvent(HoverEvent.ShowText(Component.literal("Keep RFU online features off")))
            }

        message.append(Component.literal("\n "))
            .append(policyLink("Terms of Service", "terms"))
            .append(Component.literal(" "))
            .append(policyLink("Privacy Policy", "privacy"))
            .append(Component.literal("\n "))
            .append(accept)
            .append(Component.literal(" "))
            .append(deny)

        Chat.sendMessage(message)
    }

    @Command
    object BackEndCommand : AbstractCommand("rfubackend") {
        override val description: String = "Accept, deny, or reconnect RFU back-end features."

        override fun build(builder: LiteralArgumentBuilder<FabricClientCommandSource>) {
            builder
                .then(lit("reconnect").executes {
                    if (!BackendSettings.backendAccepted) {
                        it.source.sendFeedback(TextUtils.backendAcceptMessage())
                    } else if (!World.isOnHypixel) {
                        it.source.sendFeedback(TextUtils.rfuLiteral("Join Hypixel before reconnecting to the RFU back-end.", TextStyle(LIGHT_RED)))
                    } else if (reconnectFeedbackJob?.isActive == true) {
                        it.source.sendFeedback(TextUtils.rfuLiteral("A reconnect is already in progress. ${WebSocketClient.connectionStatus}", TextStyle(YELLOW)))
                    } else {
                        reconnectWithFeedback()
                    }
                    1
                })
                .then(lit("accept").executes {
                    BackendSettings.backendAccepted = true
                    BackendSettings.decisionMade = true
                    authenticateUser()
                    RiccioFishingUtils.saveConfig()
                    it.source.sendFeedback(TextUtils.rfuLiteral("RFU online features enabled. You can change this in /rfu → Backend Settings.", TextStyle(LIGHT_GREEN)))
                    return@executes 1
                })
                .then(lit("deny").executes {
                    BackendSettings.backendAccepted = false
                    BackendSettings.decisionMade = true
                    RiccioFishingUtils.saveConfig()
                    it.source.sendFeedback(TextUtils.rfuLiteral("RFU online features are off. You can enable them in /rfu → Backend Settings.", TextStyle(GRAY)))
                    return@executes 1
                })
        }
    }
}
