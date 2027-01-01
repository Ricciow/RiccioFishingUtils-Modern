package cloud.glitchdev.rfu.party

import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.chat.registerAllowGameEvent
import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.constants.chat.PartyCommandListMode
import cloud.glitchdev.rfu.constants.chat.RegexConstants.PLAYER_REGEX
import cloud.glitchdev.rfu.events.AutoRegister
import cloud.glitchdev.rfu.events.RegisteredEvent
import cloud.glitchdev.rfu.config.categories.PartySettings
import cloud.glitchdev.rfu.utils.Coroutines
import cloud.glitchdev.rfu.utils.Chat
import cloud.glitchdev.rfu.utils.Party
import cloud.glitchdev.rfu.utils.dsl.escapeForRegex
import cloud.glitchdev.rfu.utils.dsl.isIgnored
import cloud.glitchdev.rfu.utils.dsl.removeRankTag
import cloud.glitchdev.rfu.utils.dsl.toExactRegex
import kotlinx.coroutines.delay
import kotlin.time.Duration.Companion.milliseconds

@AutoRegister
object PartyCommandManager : RegisteredEvent {
    private val commands = mutableMapOf<String, IPartyCommand>()
    private val recentlyExecuted = mutableSetOf<String>()
    private lateinit var commandRegex: Regex
    private val templateRegexCache = mutableMapOf<Pair<String, Boolean>, Regex>()

    fun updateCommandPrefix(prefix: String) {
        commandRegex = """Party > ($PLAYER_REGEX): ${Regex.escape(prefix)}(\w+)(.*)""".toExactRegex()
    }

    fun register(command: IPartyCommand) {
        commands[command.name.lowercase()] = command
        command.aliases.forEach { commands[it.lowercase()] = command }
    }

    override fun register(scope: EventScope) {
        updateCommandPrefix(PartySettings.partyCommandPrefix)
        scope.registerAllowGameEvent { _, message, _, _ ->
            if (!PartySettings.togglePartyCommands) return@registerAllowGameEvent true
            if (!message.startsWith("Party > ")) return@registerAllowGameEvent true

            val match = commandRegex.find(message) ?: return@registerAllowGameEvent true
            val matchGroups = match.groupValues
            val sender = matchGroups[1].removeRankTag()
            val commandName = matchGroups[2].lowercase()
            val argsRaw = matchGroups[3].trim()
            val args = if (argsRaw.isEmpty()) emptyList() else argsRaw.split(" ")

            val command = commands[commandName] ?: return@registerAllowGameEvent true
            
            if (shouldExecute(command, sender)) {
                val executionKey = "$sender:$commandName:$argsRaw"
                if (recentlyExecuted.contains(executionKey)) return@registerAllowGameEvent true

                command.execute(sender, args)

                recentlyExecuted.add(executionKey)
                Coroutines.launch {
                    delay((PartySettings.spamCooldown * 1000).toLong().milliseconds)
                    recentlyExecuted.remove(executionKey)
                }
            }

            true
        }
    }

    fun tryReformat(sender: String, message: String): Boolean {
        val trimmedMessage = message.trim()
        for (command in getCommands()) {
            command.responseTemplates.forEachIndexed { index, templatePair ->
                val regex = templateToRegex(templatePair.first, exact = true)
                val match = regex.matchEntire(trimmedMessage)
                if (match != null) {
                    val richResponse = command.getRichResponse(sender, trimmedMessage, index, match)
                    Chat.sendMessage(richResponse)
                    return true
                }
            }
        }
        return false
    }

    private fun templateToRegex(template: String, exact: Boolean = false): Regex {
        return templateRegexCache.getOrPut(template to exact) {
            var pattern = template.escapeForRegex()
            pattern = pattern.replace(Regex("""\\\{.*?\\\}"""), "(.*)")
            pattern = pattern.replace(" ", "\\s+")
            (if (exact) "^$pattern$" else pattern).toRegex()
        }
    }

    private fun shouldExecute(command: IPartyCommand, sender: String): Boolean {
        if (!command.isEnabled()) return false
        if (sender.isIgnored()) return false

        val isListed = PartySettings.partyCommandPlayers.any { it.trim().equals(sender, ignoreCase = true) }
        when (PartySettings.partyCommandListMode) {
            PartyCommandListMode.BLACKLIST -> if (isListed) return false
            PartyCommandListMode.WHITELIST -> if (!isListed) return false
        }
        
        val myName = mc.player?.gameProfile?.name ?: return false
        val isMe = sender == myName
        
        val permissions = command.permission

        if (isMe && PartyCommandPermission.SELF_TRIGGER !in permissions) return false
        if (PartyCommandPermission.LEADER_ONLY in permissions && !Party.isLeader) return false
        if (PartyCommandPermission.MEMBER_ONLY in permissions && (Party.isLeader || !Party.inParty)) return false

        return true
    }
    
    fun getCommands(): Collection<IPartyCommand> {
        return commands.values.distinct().filter { it.isEnabled() }
    }
}
