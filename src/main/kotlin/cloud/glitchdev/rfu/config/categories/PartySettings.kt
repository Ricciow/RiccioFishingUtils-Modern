package cloud.glitchdev.rfu.config.categories

import cloud.glitchdev.rfu.config.Category
import cloud.glitchdev.rfu.constants.chat.PartyCommandListMode
import cloud.glitchdev.rfu.constants.chat.PartyJoinRequestMode
import cloud.glitchdev.rfu.constants.chat.PartyPollMode
import cloud.glitchdev.rfu.constants.text.TextColor.LIGHT_RED
import cloud.glitchdev.rfu.constants.ui.PartyFinderGuiScale
import cloud.glitchdev.rfu.party.PartyCommandManager
import com.teamresourceful.resourcefulconfig.api.types.options.TranslatableValue

object PartySettings : Category("Party") {
    override val description: TranslatableValue
        get() = Literal("Settings for Party related features!")

    init {
        dualSeparator {
            title = "General"
        }
    }

    var partyInviteMsgs by bool(true) {
        name = Literal("Party invite messages")
        description = Literal("Sends a prompt to invite player msg when some keywords are said by player")
    }

    init {
        dualSeparator {
            title = "Party Finder"
            condition = { BackendSettings.backendAccepted }
        }

        separator {
            title = "Party Finder"
            description = "${LIGHT_RED}This feature requires backend acceptance!"
            condition = { !BackendSettings.backendAccepted }
        }
    }

    var partyFinderGuiScale by enum(PartyFinderGuiScale.DEFAULT) {
        name = Literal("Party Finder GUI Scale")
        description = Literal("The GUI scale for the Party Finder screen.")
        condition = { BackendSettings.backendAccepted }
    }

    var partyFinderAlert by bool(false) {
        name = Literal("Party Finder Alert")
        description = Literal("Sends a message in chat if there are new parties in the party finder.")
        condition = { BackendSettings.backendAccepted }
    }

    var partyRequeueAlert by bool(true) {
        name = Literal("Party Requeue Alert")
        description = Literal("Sends a message with a requeue button when your party is dequeued.")
        condition = { BackendSettings.backendAccepted }
    }

    var joinRequestMode by enum(PartyJoinRequestMode.MANUAL) {
        name = Literal("Join Request Mode")
        description = Literal("Choose how Party Finder join requests are handled: manual prompt, auto accept, or automatic party poll.")
        searchTerms = listOf("auto accept", "party finder", "join", "poll", "invite")
        condition = { BackendSettings.backendAccepted }
    }

    var peekPartyFinderKeybind by key(0) {
        name = Literal("Peek Party Finder Keybind")
        description = Literal("Keybind to peek the party finder window without opening the GUI.")
        condition = { BackendSettings.backendAccepted }
    }

    init {
        dualSeparator {
            title = "Party Polls"
            description = "Settings for party invite polls"
        }
    }

    var partyPollMode by enum(PartyPollMode.PREFER_HYPIXEL) {
        name = Literal("Poll Provider")
        description = Literal("Prefer Hypixel uses /p poll when MVP++ is available and falls back to RFU's party chat poll otherwise. Prefer RFU always uses RFU's party chat poll.")
        searchTerms = listOf("poll", "hypixel", "mvp++", "party chat", "vote")
    }

    var rfuPollDuration by int(30) {
        name = Literal("RFU Poll Duration (s)")
        description = Literal("How long RFU's custom party chat poll stays open before tallying votes.")
        range = 10..60
        slider = true
        searchTerms = listOf("poll", "duration", "timer", "vote")
    }

    var partyPollPassOnTie by bool(false) {
        name = Literal("Pass Poll on Tie")
        description = Literal("Invites the user if a party poll ends in a tie (requires at least 1 Yes vote)")
        searchTerms = listOf("poll", "tie", "majority", "vote")
    }

    init {
        dualSeparator {
            title = "Party Commands"
            description = "Settings for party commands triggered via !command"
        }
    }

    var togglePartyCommands by reloadableBoolean(true) {
        name = Literal("Toggle Party Commands")
        description = Literal("Enables or disables all party commands triggered via chat.")
    }

    var partyCommandPrefix by observable(string("!") {
        name = Literal("Command Prefix")
        description = Literal("The prefix used to trigger party commands (e.g. !help)")
        condition = { togglePartyCommands }
    }) { _, newValue -> PartyCommandManager.updateCommandPrefix(newValue) }

    var spamCooldown by float(3f) {
        name = Literal("Command Cooldown (s)")
        description = Literal("The cooldown period in seconds for party commands. Set to 0 to disable.")
        range = 0f..10f
        slider = true
        condition = { togglePartyCommands }
    }

    init {
        dualSeparator {
            title = "Party Command Access"
            description = "Choose who can trigger party commands"
            condition = { togglePartyCommands }
        }
    }

    var partyCommandListMode by enum(PartyCommandListMode.BLACKLIST) {
        name = Literal("List Mode")
        description = Literal("Blacklist blocks listed players. Whitelist only allows listed players.")
        condition = { togglePartyCommands }
    }

    val partyCommandPlayers by list(listOf<String>()) {
        name = Literal("Player Names")
        description = Literal("Player usernames to blacklist or whitelist. Case insensitive.")
        condition = { togglePartyCommands }
    }

    init {
        dualSeparator {
            title = "Commands"
            description = "Select which commands are enabled"
            condition = { togglePartyCommands }
        }
    }

    var toggleHelpCommand by bool(true) {
        name = Literal("Enable Help Command")
        description = Literal("Enables or disables the !help party command.")
        condition = { togglePartyCommands }
    }

    var toggleWarpCommand by reloadableBoolean(true) {
        name = Literal("Enable Warp Command")
        description = Literal("Enables or disables the !warp party command.")
        condition = { togglePartyCommands }
    }

    var warpOnMutedMessage by bool(true) {
        name = Literal("Warp on Muted Messages")
        description = Literal("Treats the I'm muted message as a !warp command.")
        condition = { togglePartyCommands && toggleWarpCommand }
    }

    var toggleToggleWarpCommand by bool(true) {
        name = Literal("Enable Togglewarp Command")
        description = Literal("Enables or disables the !togglewarp party command.")
        condition = { togglePartyCommands }
    }

    var toggleSinceCommand by bool(true) {
        name = Literal("Enable Since Command")
        description = Literal("Enables or disables the !since party command.")
        condition = { togglePartyCommands }
    }

    var toggleStreakCommand by bool(true) {
        name = Literal("Enable Streak Command")
        description = Literal("Enables or disables the !streak party command.")
        condition = { togglePartyCommands }
    }

    var toggleAllInviteCommand by bool(true) {
        name = Literal("Enable AllInvite Command")
        description = Literal("Enables or disables the !allinv party command.")
        condition = { togglePartyCommands }
    }

    var toggleTransferCommand by bool(true) {
        name = Literal("Enable Transfer Command")
        description = Literal("Enables or disables the !pt party command.")
        condition = { togglePartyCommands }
    }

    var toggleCoordsCommand by bool(true) {
        name = Literal("Enable Coords Command")
        description = Literal("Enables or disables the !coords party command.")
        condition = { togglePartyCommands }
    }

    var toggleSchCommand by bool(true) {
        name = Literal("Enable Sch Command")
        description = Literal("Enables or disables the !sch party command.")
        condition = { togglePartyCommands }
    }

    var toggleXphCommand by bool(true) {
        name = Literal("Enable Xph Command")
        description = Literal("Enables or disables the !xph party command.")
        condition = { togglePartyCommands }
    }

    var toggleScCommand by bool(true) {
        name = Literal("Enable SC Command")
        description = Literal("Enables or disables the !sc party command.")
        condition = { togglePartyCommands }
    }

    var togglePbCommand by bool(true) {
        name = Literal("Enable PB Command")
        description = Literal("Enables or disables the !pb party command.")
        condition = { togglePartyCommands }
    }

    var toggleDropCommand by bool(true) {
        name = Literal("Enable Drop Command")
        description = Literal("Enables or disables the !drop party command.")
        condition = { togglePartyCommands }
    }
}
