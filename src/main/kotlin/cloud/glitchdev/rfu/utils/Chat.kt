package cloud.glitchdev.rfu.utils

import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.chat.registerAnyChatEvent
import cloud.glitchdev.rfu.events.managers.chat.registerSendCommandEvent
import cloud.glitchdev.rfu.events.managers.connection.registerPacketSentEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket
import net.minecraft.network.protocol.game.ServerboundChatCommandSignedPacket
import net.minecraft.network.protocol.game.ServerboundChatPacket
import cloud.glitchdev.rfu.constants.text.TextColor
import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.data.other.OtherManager
import cloud.glitchdev.rfu.data.other.data.InstantEntry
import cloud.glitchdev.rfu.events.AutoRegister
import cloud.glitchdev.rfu.events.RegisteredEvent
import cloud.glitchdev.rfu.utils.dsl.toExactRegex
import kotlinx.coroutines.delay
import kotlin.time.Clock
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@AutoRegister
object Chat : RegisteredEvent {
    const val MUTE_SAVE_FIELD = "mute_expiration"
    val MUTE_REGEX = """Your mute will expire in\s+(?:(\d+)\s*d)?\s*(?:(\d+)\s*h)?\s*(?:(\d+)\s*m)?\s*(?:(\d+)\s*s)?""".toExactRegex()
    private val CHAT_COMMAND_PREFIXES = listOf("pc ", "gc ", "ac ", "oc ", "cc ", "msg ", "w ", "tell ", "r ")

    private val commandQueue: ArrayDeque<String> = ArrayDeque()
    private var isRunning = false
    @Volatile
    private var lastMessage = Instant.DISTANT_PAST
    private var lastMuteReminder = Instant.DISTANT_PAST
    var isSendingModMessage = false
    var isSendingModCommand = false
    private val commandCooldown = 1100

    val isMuted: Boolean
        get() = muteExpiration != null

    var muteExpiration: Instant?
        get() {
            val expireTime = (OtherManager.getField(MUTE_SAVE_FIELD) as? InstantEntry)?.value ?: return null
            return if (Clock.System.now() < expireTime) expireTime else null
        }
        set(value) {
            if (value == null) lastMuteReminder = Instant.DISTANT_PAST
            OtherManager.setField(MUTE_SAVE_FIELD, InstantEntry(value))
            OtherManager.file.save()
        }

    override fun register(scope: EventScope) {
        scope.registerSendCommandEvent { command ->
            if (!command.startsWith("rfu", ignoreCase = true)) {
                lastMessage = Clock.System.now()
            }
            true
        }

        scope.registerAnyChatEvent(MUTE_REGEX) { _, _, matches ->
            val groups = matches?.groupValues ?: return@registerAnyChatEvent
            val days = groups.getOrNull(1)?.toLongOrNull() ?: 0L
            val hours = groups.getOrNull(2)?.toLongOrNull() ?: 0L
            val minutes = groups.getOrNull(3)?.toLongOrNull() ?: 0L
            val seconds = groups.getOrNull(4)?.toLongOrNull() ?: 0L

            val totalSeconds = days * 86400L + hours * 3600L + minutes * 60L + seconds
            if (totalSeconds > 0) {
                val expiresAt = Clock.System.now() + totalSeconds.seconds
                muteExpiration = expiresAt
                RFULogger.dev("Mute detected, expires at: $expiresAt")
                synchronized(commandQueue) {
                    commandQueue.removeAll { isChatMessage(it) }
                }
            }
        }

        scope.registerPacketSentEvent(priority = 100) { packet, cancelable ->
            if (cancelable.isCancelled()) return@registerPacketSentEvent
            if (packet is ServerboundChatCommandPacket ||
                packet is ServerboundChatCommandSignedPacket ||
                packet is ServerboundChatPacket
            ) {
                lastMessage = Clock.System.now()
            }
        }
    }

    fun isChatMessage(command: String): Boolean {
        val trimmed = command.trimStart()
        return CHAT_COMMAND_PREFIXES.any { trimmed.startsWith(it, ignoreCase = true) }
    }

    private fun isBlockedByMute(command: String): Boolean {
        if (!isMuted || !isChatMessage(command)) return false
        mc.execute {
            if (!isMuted) return@execute
            val now = Clock.System.now()
            if (now - lastMuteReminder < 60.minutes) return@execute
            lastMuteReminder = now
            sendMessage(TextUtils.rfuLiteral(
                "Automatic chat messages and party replies are paused because RFU has a saved mute timer. " +
                    "If you are not muted, use /rfuunmuteme to clear it.",
                TextColor.YELLOW
            ))
        }
        return true
    }

    private fun processQueue() {
        synchronized(commandQueue) {
            if (isRunning) return
            isRunning = true
        }

        Coroutines.launch {
            var released = false
            try {
                while (true) {
                    val command = synchronized(commandQueue) {
                        val next = commandQueue.removeFirstOrNull()
                        if (next == null) {
                            isRunning = false
                            released = true
                        }
                        next
                    } ?: break

                    if (isBlockedByMute(command)) {
                        continue
                    }

                    if (command.startsWith("pc ") && !Party.inParty) {
                        continue
                    }

                    while (true) {
                        val timeSince = (Clock.System.now() - lastMessage).inWholeMilliseconds
                        val waitTime = commandCooldown - timeSince
                        if (waitTime <= 0) break
                        delay(waitTime.milliseconds)
                    }

                    lastMessage = Clock.System.now()
                    mc.execute {
                        isSendingModCommand = true
                        try {
                            mc.connection?.sendCommand(command)
                        } finally {
                            isSendingModCommand = false
                        }
                    }
                }
            } finally {
                if (!released) {
                    synchronized(commandQueue) {
                        isRunning = false
                    }
                }
            }
        }
    }

    fun sendCommand(command : String) {
        if (isBlockedByMute(command)) return
        synchronized(commandQueue) {
            commandQueue.add(command)
        }
        processQueue()
    }

    fun sendPartyMessage(message : String) {
        if (message.length > 240) {
            val chunks = message.chunked(230)
            chunks.forEachIndexed { index, chunk ->
                sendCommand("pc (${index + 1}/${chunks.size}) $chunk")
            }
        } else {
            sendCommand("pc $message")
        }
    }

    fun sendMessage(message : Component) {
        //Ensure it's in the render thread.
        mc.execute {
            isSendingModMessage = true
            try {
                mc.player?.sendSystemMessage(message)
            } finally {
                isSendingModMessage = false
            }
        }
    }

    fun sendPreviewPartyMessage(message : String) {
        val username = User.getUsername()
        val formatted = "${TextColor.LIGHT_BLUE}Party ${TextColor.DARK_GRAY}> ${TextColor.GRAY}$username${TextColor.WHITE}: $message"
        sendMessage(Component.literal(formatted))
    }
}