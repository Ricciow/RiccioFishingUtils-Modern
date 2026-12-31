package cloud.glitchdev.rfu.feature.other.ignore

import cloud.glitchdev.rfu.constants.text.TextColor
import cloud.glitchdev.rfu.constants.text.TextEffects
import cloud.glitchdev.rfu.data.other.OtherManager
import cloud.glitchdev.rfu.data.other.data.StringSetEntry
import cloud.glitchdev.rfu.party.PartyFinderManager
import cloud.glitchdev.rfu.utils.Party
import cloud.glitchdev.rfu.utils.Tablist
import cloud.glitchdev.rfu.utils.TextUtils
import cloud.glitchdev.rfu.utils.User
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.chat.MutableComponent
import net.minecraft.network.chat.Style

object IgnoreUtils {
    private val USERNAME_REGEX = """^[A-Za-z0-9_]{1,16}$""".toRegex()

    enum class AddResult {
        ADDED,
        ALREADY_IGNORED,
        INVALID_USERNAME,
        SELF_IGNORED
    }

    data class RemoveResult(
        val removed: Boolean,
        val displayName: String
    )

    fun getIgnoredEntry(): StringSetEntry {
        return OtherManager.getField("ignored_users") { StringSetEntry() } as StringSetEntry
    }

    fun saveIgnoredEntry(entry: StringSetEntry) {
        OtherManager.setField("ignored_users", entry)
        OtherManager.file.save()
    }

    fun isValidUsername(username: String): Boolean {
        return USERNAME_REGEX.matches(username.trim())
    }

    fun isSelf(username: String): Boolean {
        return User.getUsername().equals(username.trim(), ignoreCase = true)
    }

    fun add(username: String): AddResult {
        val trimmed = username.trim()
        if (!isValidUsername(trimmed)) return AddResult.INVALID_USERNAME
        if (isSelf(trimmed)) return AddResult.SELF_IGNORED

        val entry = getIgnoredEntry()
        if (!entry.add(trimmed)) return AddResult.ALREADY_IGNORED

        saveIgnoredEntry(entry)
        PartyFinderManager.refreshParties()
        return AddResult.ADDED
    }

    fun remove(username: String): RemoveResult {
        val trimmed = username.trim()
        val entry = getIgnoredEntry()
        val displayName = entry.findExact(trimmed) ?: trimmed
        if (!entry.remove(trimmed)) return RemoveResult(false, displayName)

        saveIgnoredEntry(entry)
        PartyFinderManager.refreshParties()
        return RemoveResult(true, displayName)
    }

    fun clear(): Int {
        val entry = getIgnoredEntry()
        val removed = entry.clear()
        if (removed > 0) {
            saveIgnoredEntry(entry)
            PartyFinderManager.refreshParties()
        }
        return removed
    }

    fun getAddSuggestions(): List<String> {
        val entry = getIgnoredEntry()
        val seen = linkedMapOf<String, String>()

        val candidates = buildList {
            addAll(Tablist.getPlayerNames())
            addAll(Party.members.keys)
            addAll(PartyFinderManager.parties.map { it.user })
        }

        for (raw in candidates) {
            val trimmed = raw.trim()
            if (!isValidUsername(trimmed)) continue
            if (isSelf(trimmed)) continue
            if (entry.contains(trimmed)) continue
            seen.putIfAbsent(trimmed.lowercase(), trimmed)
        }

        return seen.values.sortedBy { it.lowercase() }
    }

    fun getRemoveSuggestions(): List<String> {
        return getIgnoredEntry().getAll()
    }

    fun clickableButton(
        label: String,
        command: String,
        hover: String,
        color: TextColor = TextColor.YELLOW
    ): MutableComponent {
        return Component.literal("$color${TextEffects.BOLD}[$label]")
            .setStyle(
                Style.EMPTY
                    .withClickEvent(ClickEvent.RunCommand(command))
                    .withHoverEvent(HoverEvent.ShowText(Component.literal(hover)))
            )
    }

    fun suggestHelpLine(usage: String, suggestion: String, description: String): MutableComponent {
        return TextUtils.rfuLiteral("${TextColor.GOLD}$usage${TextColor.GRAY} - $description")
            .withStyle(
                Style.EMPTY
                    .withClickEvent(ClickEvent.SuggestCommand(suggestion))
                    .withHoverEvent(HoverEvent.ShowText(Component.literal("${TextColor.YELLOW}Click to fill: $suggestion")))
            )
    }

    fun showHelp(source: FabricClientCommandSource) {
        source.sendFeedback(TextUtils.rfuLiteral("--- RFU Ignore Help ---", TextColor.YELLOW))
        source.sendFeedback(suggestHelpLine("/rfuignore add <username>", "/rfuignore add ", "Add a user to the ignore list"))
        source.sendFeedback(suggestHelpLine("/rfuignore remove <username>", "/rfuignore remove ", "Remove a user from the ignore list"))
        source.sendFeedback(suggestHelpLine("/rfuignore removeall", "/rfuignore removeall", "Clear the entire ignore list"))
        source.sendFeedback(suggestHelpLine("/rfuignore list [page]", "/rfuignore list ", "List ignored users"))
    }
}
