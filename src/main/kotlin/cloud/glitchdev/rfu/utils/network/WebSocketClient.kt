package cloud.glitchdev.rfu.utils.network

import cloud.glitchdev.rfu.RiccioFishingUtils.WS_URL
import cloud.glitchdev.rfu.RiccioFishingUtils.RFU_VERSION
import cloud.glitchdev.rfu.config.categories.DevSettings
import cloud.glitchdev.rfu.constants.text.TextColor
import cloud.glitchdev.rfu.utils.RFULogger
import cloud.glitchdev.rfu.events.managers.ui.ErrorEvents
import cloud.glitchdev.rfu.events.managers.player.AfkEvents
import cloud.glitchdev.rfu.events.managers.connection.ConnectionStatusChangedEventManager
import cloud.glitchdev.rfu.utils.Coroutines
import com.google.gson.Gson
import java.net.URI
import java.net.ConnectException
import java.net.UnknownHostException
import java.net.http.HttpClient
import java.net.http.HttpTimeoutException
import java.net.http.WebSocket
import java.net.http.WebSocketHandshakeException
import java.nio.channels.UnresolvedAddressException
import javax.net.ssl.SSLException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.util.concurrent.CompletionStage
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.pow
import kotlin.time.Duration.Companion.milliseconds

object WebSocketClient {
    private const val STABLE_CONNECTION_RESET_MS = 120_000L

    private val client = HttpClient.newHttpClient()
    private val USER_AGENT = "Java-http-client/${System.getProperty("java.version")} rfu:${RFU_VERSION.friendlyString}"
    @Volatile
    private var webSocket: WebSocket? = null
    @Volatile
    private var sendQueue: SendQueue? = null
    private val subscriptionLock = Any()
    @Volatile
    private var isStompConnected = false
    private val subscriptions = ConcurrentHashMap<String, (String) -> Unit>()
    private val gson = Gson()
    @Volatile
    private var lastAuthToken: String? = null
    private val reconnectAttempts = AtomicInteger(0)
    private val isReconnectingFlag = AtomicBoolean(false)
    private val isConnectingFlag = AtomicBoolean(false)
    private val connectionGeneration = AtomicLong(0L)
    @Volatile
    private var heartbeatJob: Job? = null
    @Volatile
    private var reconnectJob: Job? = null
    @Volatile
    private var stableConnectionResetJob: Job? = null
    @Volatile
    private var nextReconnectAt = 0L
    @Volatile
    private var disconnectReason: String? = null
    @Volatile
    var lastConnectionIssue: String? = null
        private set

    val connectionStatus: String
        get() {
            val authenticationStatus = Network.authenticationStatus
            return when {
                isConnected -> "${TextColor.LIGHT_GREEN}Connected."
                authenticationStatus != null -> authenticationStatus
                isConnectingFlag.get() -> "${TextColor.YELLOW}Connecting to the RFU back-end..."
                isReconnectingFlag.get() -> {
                    val seconds = ((nextReconnectAt - System.currentTimeMillis() + 999) / 1000).coerceAtLeast(0)
                    "${TextColor.LIGHT_RED}Retrying in ${seconds}s (attempt ${reconnectAttempts.get()})."
                }
                disconnectReason == "AFK" && AfkEvents.isAfk -> "${TextColor.LIGHT_RED}Connection paused while AFK. Move to auto-reconnect."
                else -> "${TextColor.LIGHT_RED}No active connection."
            }
        }
    
    @Volatile
    var isConnected = false
        private set(value) {
            if (field != value) {
                field = value
                ConnectionStatusChangedEventManager.runTasks(value)
            }
        }

    fun connect(authToken: String) {
        lastAuthToken = authToken
        if (isConnected || isReconnectingFlag.get()) return
        if (!isConnectingFlag.compareAndSet(false, true)) return

        val attemptGen = connectionGeneration.incrementAndGet()
        disconnectReason = null
        val wsUrl = WS_URL
        RFULogger.dev("Connecting to WebSocket: $wsUrl")
        
        client.newWebSocketBuilder()
            .header("User-Agent", USER_AGENT)
            .buildAsync(URI.create(wsUrl), object : WebSocket.Listener {
                private val textBuffer = StringBuilder()

                override fun onOpen(webSocket: WebSocket) {
                    if (connectionGeneration.get() != attemptGen) {
                        try { webSocket.sendClose(WebSocket.NORMAL_CLOSURE, "Superseded") } catch (_: Exception) {}
                        return
                    }
                    RFULogger.dev("WebSocket Opened (URL: $wsUrl), sending CONNECT frame...")
                    isReconnectingFlag.set(false)
                    this@WebSocketClient.webSocket = webSocket
                    val queue = SendQueue(webSocket)
                    sendQueue?.close()
                    sendQueue = queue
                    val tokenWithBearer = if (authToken.startsWith("Bearer ")) authToken else "Bearer $authToken"
                    sendFrame(queue, "CONNECT", mapOf(
                        "accept-version" to "1.1,1.2",
                        "heart-beat" to "10000,10000",
                        "Authorization" to tokenWithBearer
                    ))
                    webSocket.request(1)
                }

                override fun onText(webSocket: WebSocket, data: CharSequence, last: Boolean): CompletionStage<*>? {
                    textBuffer.append(data)
                    if (last) {
                        val message = textBuffer.toString()
                        textBuffer.setLength(0)
                        try {
                            handleMessage(webSocket, message)
                        } catch (e: Exception) {
                            RFULogger.error("Error handling WebSocket message: ", e)
                        }
                    }
                    webSocket.request(1)
                    return null
                }

                override fun onClose(webSocket: WebSocket, statusCode: Int, reason: String): CompletionStage<*>? {
                    textBuffer.setLength(0)
                    RFULogger.info("WebSocket Closed: $statusCode $reason")
                    if (connectionGeneration.get() != attemptGen || this@WebSocketClient.webSocket !== webSocket) {
                        return null
                    }
                    if (lastAuthToken != null && lastConnectionIssue == null) {
                        val reasonSuffix = if (reason.isNotBlank()) ": $reason" else ""
                        lastConnectionIssue = "The server closed the connection (code $statusCode$reasonSuffix)."
                    }
                    clearActiveConnection()
                    if (statusCode != WebSocket.NORMAL_CLOSURE) {
                        attemptReconnect()
                    }
                    return null
                }

                override fun onError(webSocket: WebSocket, error: Throwable) {
                    textBuffer.setLength(0)
                    RFULogger.error("WebSocket Error (on Listener): ", error)
                    if (connectionGeneration.get() != attemptGen || (this@WebSocketClient.webSocket !== webSocket && this@WebSocketClient.webSocket != null)) {
                        return
                    }
                    lastConnectionIssue = describeConnectionError(error)
                    clearActiveConnection()
                    attemptReconnect()
                }
            }).thenAccept { ws ->
                RFULogger.dev("WebSocket buildAsync successful")
                if (connectionGeneration.get() != attemptGen) {
                    try { ws.sendClose(WebSocket.NORMAL_CLOSURE, "Superseded") } catch (_: Exception) {}
                } else if (webSocket == null) {
                    webSocket = ws
                }
            }.exceptionally { error ->
                RFULogger.error("WebSocket buildAsync failed: ", error)
                if (connectionGeneration.get() == attemptGen) {
                    lastConnectionIssue = describeConnectionError(error)
                    isReconnectingFlag.set(false)
                    isConnectingFlag.set(false)
                    attemptReconnect()
                }
                null
            }
    }

    private fun describeConnectionError(error: Throwable): String {
        val causes = generateSequence(error) { it.cause }.toList()
        val handshake = causes.filterIsInstance<WebSocketHandshakeException>().firstOrNull()
        return when {
            causes.any { it is UnknownHostException || it is UnresolvedAddressException } -> "Could not resolve the RFU server address (DNS)."
            causes.any { it is HttpTimeoutException } -> "The connection to RFU timed out."
            causes.any { it is ConnectException } -> "Could not reach the RFU server."
            causes.any { it is SSLException } -> "Could not establish a secure connection to RFU (TLS)."
            handshake != null -> "The server rejected the connection (HTTP ${handshake.response.statusCode()})."
            else -> "Connection failed (${causes.last().javaClass.simpleName}). Check latest.log for details."
        }
    }

    private fun attemptReconnect() {
        if (isConnected || lastAuthToken == null) return
        if (!isReconnectingFlag.compareAndSet(false, true)) return
        
        val attempt = reconnectAttempts.incrementAndGet()
        val baseDelay = minOf(2.0.pow(attempt.coerceAtMost(6)), 60.0).toLong()
        val jitter = (Math.random() * 5).toLong()
        val delaySeconds = baseDelay + jitter
        nextReconnectAt = System.currentTimeMillis() + delaySeconds * 1000
        RFULogger.info("Attempting to reconnect WebSocket in $delaySeconds seconds (attempt $attempt)...")
        
        reconnectJob = Coroutines.launch {
            delay((delaySeconds * 1000).milliseconds)
            isReconnectingFlag.set(false)
            nextReconnectAt = 0L
            
            if (Network.isTokenExpired()) {
                RFULogger.dev("Token expired during reconnect, re-authenticating...")
                Network.authenticateUser(onFailure = { attemptReconnect() })
            } else {
                lastAuthToken?.let { connect(it) }
            }
        }
    }

    private fun handleMessage(ws: WebSocket, message: String) {
        if (message.isBlank()) return
        for (rawFrame in message.split('\u0000')) {
            val frame = rawFrame.trimStart('\r', '\n')
            if (frame.isNotBlank()) {
                handleFrame(ws, frame)
            }
        }
    }

    private fun handleFrame(ws: WebSocket, frameData: String) {
        val lines = frameData.split("\n")
        if (lines.isEmpty() || lines[0].isBlank()) return
        
        val command = lines[0].trim()
        val headers = mutableMapOf<String, String>()
        var bodyIndex = -1
        
        for (i in 1 until lines.size) {
            val line = lines[i].trim()
            if (line.isEmpty()) {
                bodyIndex = i + 1
                break
            }
            val parts = line.split(":", limit = 2)
            if (parts.size == 2) {
                headers[parts[0]] = parts[1]
            }
        }
        
        val body = if (bodyIndex != -1 && bodyIndex < lines.size) {
            lines.subList(bodyIndex, lines.size).joinToString("\n").trimEnd { it == '\u0000' }
        } else ""

        if (DevSettings.devMode) {
            RFULogger.dev("STOMP:\n--- Incoming STOMP Frame ---\n" +
                    "Command: $command\n" +
                    "Headers: $headers\n" +
                    "Body: ${body.ifEmpty { "(empty)" }}\n" +
                    "---------------------------")
        }

        if (command == "CONNECTED") {
            if (webSocket !== ws) return
            val activeQueue = sendQueue ?: return

            lastConnectionIssue = null
            isConnectingFlag.set(false)
            RFULogger.info("STOMP Connected")

            stableConnectionResetJob?.cancel()
            stableConnectionResetJob = Coroutines.launch {
                delay(STABLE_CONNECTION_RESET_MS.milliseconds)
                if (isActive && isConnected && webSocket === ws) {
                    reconnectAttempts.set(0)
                }
            }

            synchronized(subscriptionLock) {
                if (webSocket !== ws) return
                subscriptions["/user/queue/errors"] = { msg ->
                    try {
                        val map = gson.fromJson(msg, Map::class.java)
                        val errorMsg = map["message"]?.toString() ?: "Unknown error"
                        val origin = map["origin"]?.toString() ?: "UNKNOWN"
                        ErrorEvents.runTasks(errorMsg, origin)
                    } catch (e: Exception) {
                        RFULogger.error("Error parsing backend error message: ", e)
                    }
                }

                subscriptions.keys.sortedBy { it.startsWith("/app/") }.forEach { topic ->
                    RFULogger.dev("Re-subscribing to $topic after reconnection")
                    sendSubscribe(activeQueue, topic)
                }
                isStompConnected = true
            }

            isConnected = true

            heartbeatJob?.cancel()
            heartbeatJob = Coroutines.launch {
                while (isActive && isConnected) {
                    delay(30000.milliseconds)
                    sendQueue?.enqueue("\n", "STOMP heartbeat")
                }
            }
        } else if (command == "MESSAGE") {
            val destination = headers["destination"]
            if (destination != null) {
                if (subscriptions.containsKey(destination)) {
                    subscriptions[destination]?.invoke(body)
                } else {
                    RFULogger.dev("No subscription found for destination: $destination")
                }
            }
        } else if (command == "ERROR") {
            lastConnectionIssue = "The RFU back-end rejected the session. Try /rfubackend reconnect."
            isConnectingFlag.set(false)
            RFULogger.error("Received STOMP ERROR frame:\nHeaders: $headers\nBody: $body")
        } else {
            RFULogger.dev("Unhandled STOMP command: $command")
        }
    }

    fun subscribe(topic: String, callback: ((String) -> Unit)? = null) {
        val queueToSend = synchronized(subscriptionLock) {
            if (callback != null) {
                subscriptions[topic] = callback
            }
            if (isStompConnected) sendQueue else null
        }

        if (queueToSend != null) {
            sendSubscribe(queueToSend, topic)
        } else {
            RFULogger.dev("Queued subscription for $topic (not connected yet)")
        }
    }

    private fun sendSubscribe(queue: SendQueue, topic: String) {
        sendFrame(queue, "SUBSCRIBE", mapOf(
            "id" to "sub-${topic.hashCode()}",
            "destination" to topic
        ))
    }

    fun send(destination: String, payload: Any) {
        val queue = if (isStompConnected) sendQueue else null
        if (queue != null) {
            val body = payload as? String ?: gson.toJson(payload)
            sendFrame(queue, "SEND", mapOf(
                "destination" to destination,
                "content-type" to "application/json"
            ), body)
        }
    }

    private fun sendFrame(queue: SendQueue, command: String, headers: Map<String, String>, body: String = "") {
        val frame = StringBuilder()
        frame.append(command).append("\r\n")
        headers.forEach { [k, v] ->
            frame.append(k).append(":").append(v).append("\r\n")
        }
        frame.append("\r\n")
        frame.append(body)
        frame.append("\u0000")
        
        if (DevSettings.devMode) {
            RFULogger.dev("STOMP:\n---- Outgoing STOMP Frame ---\n" +
                    "Command: $command\n" +
                    "Headers: $headers\n" +
                    "Body: ${body.ifEmpty { "(empty)" }}\n" +
                    "---------------------------")
        }

        queue.enqueue(frame.toString(), "STOMP $command frame")
    }

    private fun clearActiveConnection() {
        synchronized(subscriptionLock) {
            isStompConnected = false
        }
        stableConnectionResetJob?.cancel()
        stableConnectionResetJob = null
        heartbeatJob?.cancel()
        heartbeatJob = null
        sendQueue?.close()
        sendQueue = null
        webSocket = null
        isConnected = false
        isConnectingFlag.set(false)
    }

    fun disconnect(reason: String = "Disconnecting") {
        connectionGeneration.incrementAndGet()
        val ws = webSocket
        if (ws != null) RFULogger.info("WebSocket Disconnecting: $reason")
        disconnectReason = reason
        lastConnectionIssue = null
        reconnectJob?.cancel()
        reconnectJob = null
        nextReconnectAt = 0L
        reconnectAttempts.set(0)
        lastAuthToken = null
        clearActiveConnection()
        isReconnectingFlag.set(false)
        ws?.sendClose(WebSocket.NORMAL_CLOSURE, reason)
    }

    private class SendQueue(private val ws: WebSocket) {
        private data class PendingSend(val text: String, val label: String)

        private val lock = Any()
        private val queue = ArrayDeque<PendingSend>()
        private var inFlight = false
        private var closed = false

        fun enqueue(text: String, label: String) {
            val initial = synchronized(lock) {
                if (closed) return
                if (!inFlight) {
                    inFlight = true
                    PendingSend(text, label)
                } else {
                    queue.addLast(PendingSend(text, label))
                    null
                }
            }
            if (initial != null) {
                sendLoop(initial)
            }
        }

        fun close() {
            synchronized(lock) {
                closed = true
                queue.clear()
            }
        }

        private fun sendLoop(initial: PendingSend) {
            var current: PendingSend? = initial
            while (current != null) {
                val item = current
                val future = try {
                    ws.sendText(item.text, true)
                } catch (e: Exception) {
                    RFULogger.error("Error sending ${item.label}: ", e)
                    null
                }

                if (future != null) {
                    if (!future.isDone) {
                        future.whenComplete { _, error ->
                            if (error != null) {
                                RFULogger.error("Error sending ${item.label}: ", error)
                            }
                            val next = pollNext()
                            if (next != null) {
                                sendLoop(next)
                            }
                        }
                        return
                    }
                    future.whenComplete { _, error ->
                        if (error != null) {
                            RFULogger.error("Error sending ${item.label}: ", error)
                        }
                    }
                }

                current = pollNext()
            }
        }

        private fun pollNext(): PendingSend? = synchronized(lock) {
            if (closed) {
                inFlight = false
                queue.clear()
                return null
            }
            val head = queue.removeFirstOrNull()
            if (head == null) {
                inFlight = false
                return null
            }
            head
        }
    }
}
