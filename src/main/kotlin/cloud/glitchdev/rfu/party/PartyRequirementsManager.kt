package cloud.glitchdev.rfu.party

import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.inventory.registerContainerOpenEvent
import cloud.glitchdev.rfu.constants.text.TextColor
import cloud.glitchdev.rfu.constants.skyblock.SkillType
import cloud.glitchdev.rfu.constants.skyblock.Skills
import cloud.glitchdev.rfu.data.other.OtherManager
import cloud.glitchdev.rfu.data.other.data.BooleanEntry
import cloud.glitchdev.rfu.events.AutoRegister
import cloud.glitchdev.rfu.events.RegisteredEvent
import cloud.glitchdev.rfu.model.party.FishingParty
import cloud.glitchdev.rfu.utils.dsl.toUnformattedString
import net.minecraft.core.component.DataComponents
import cloud.glitchdev.rfu.model.party.PlayerRequisitesResult
import cloud.glitchdev.rfu.utils.User
import cloud.glitchdev.rfu.utils.SkillTracker
import cloud.glitchdev.rfu.utils.dsl.compact
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

@AutoRegister
object PartyRequirementsManager : RegisteredEvent {
    private val DEFAULT_REFRESH_COOLDOWN = 5.minutes
    private val expertGuideTitle = Regex("""(?:\(\d+/\d+\) )?Guide ➜ Expert""")
    private var playerRequisites: PlayerRequisitesResult? = null
    var lastRequisitesFetchTime: Instant? = null
        private set
    private var nextRefreshTime: Instant? = null
    var cachedProfileId: String? = null
        private set

    sealed class PartyValidationResult {
        object Success : PartyValidationResult()
        data class Invalid(val failures: List<PartyValidationResult>) : PartyValidationResult()
        object MissingBrainFood : PartyValidationResult()
        data class MissingRequisite(val requisiteKey: String, val requisiteName: String) : PartyValidationResult()

        val isSuccess: Boolean get() = this is Success

        fun containsMissingBrainFood(): Boolean = when (this) {
            is MissingBrainFood -> true
            is Invalid -> failures.any { it.containsMissingBrainFood() }
            else -> false
        }

        private fun collectServerFailures(): List<MissingRequisite> = when (this) {
            is MissingRequisite -> listOf(this)
            is Invalid -> failures.flatMap { it.collectServerFailures() }
            else -> emptyList()
        }

        private fun getCoreErrorMessage(): String {
            return when (this) {
                is Success -> ""
                is Invalid -> failures.joinToString("\n\n") { it.getCoreErrorMessage() }
                is MissingBrainFood -> "You must eat 5 Brain Food!\n${TextColor.GRAY}If you already have, open Consumables Tasks in /levels or click Guide me for directions."
                is MissingRequisite -> "You do not meet the requirement: $requisiteName!"
            }
        }

        fun getErrorMessage(): String {
            val coreMessage = getCoreErrorMessage()
            val serverFailures = collectServerFailures()
            if (serverFailures.isEmpty()) return coreMessage

            val remaining = remainingRefreshCooldown()
            val hint = when {
                remaining != null && remaining > Duration.ZERO -> {
                    val waitText = formatCooldown(remaining)
                    when {
                        serverFailures.size == 1 && serverFailures.first().requisiteKey == "fishing_xp" ->
                            "Your profile was recently checked. If you just leveled up, try again in $waitText."
                        serverFailures.size == 1 ->
                            "Your profile was recently checked. If you just met this requirement, try again in $waitText."
                        else ->
                            "Your profile was recently checked. If you just met these requirements, try again in $waitText."
                    }
                }
                containsClientOnlyFailure() ->
                    "Your profile will be re-checked after you meet the Brain Food requirement."
                else -> null
            } ?: return coreMessage

            val separator = if (this is Invalid) "\n\n" else "\n"
            return "$coreMessage$separator${TextColor.GRAY}$hint"
        }
    }

    fun updatePlayerRequisites(result: PlayerRequisitesResult, profileId: String? = User.profileId) {
        val now = Clock.System.now()
        val retryDelay = result.retryTime?.coerceAtLeast(0L)?.milliseconds ?: DEFAULT_REFRESH_COOLDOWN
        playerRequisites = result
        cachedProfileId = profileId
        lastRequisitesFetchTime = now
        nextRefreshTime = now + retryDelay
        PartyFinderManager.refreshParties()
    }

    fun clearPlayerRequisites() {
        playerRequisites = null
        cachedProfileId = null
        lastRequisitesFetchTime = null
        nextRefreshTime = null
        PartyFinderManager.refreshParties()
    }

    fun hasEnderman9(): Boolean {
        return playerRequisites?.requisites?.get("enderman_9") ?: true
    }

    var hasBrainFood: Boolean
        get() = (OtherManager.getField("brain_food") as? BooleanEntry)?.value ?: false
        set(value) {
            OtherManager.setField("brain_food", BooleanEntry(value))
            OtherManager.file.save()
            PartyFinderManager.refreshParties()
        }

    override fun register(scope: EventScope) {
        scope.registerContainerOpenEvent { containerName, _, items ->
            if (hasBrainFood) return@registerContainerOpenEvent

            val completed = when {
                containerName == "Tasks ➜ Consumables" -> {
                    val brainFoodItem = items.find {
                        it.hoverName.toUnformattedString().contains("Brain Food", ignoreCase = true)
                    }
                    brainFoodItem?.get(DataComponents.LORE)?.lines()?.any {
                        it.toUnformattedString().contains("Total Progress: 100%", ignoreCase = true)
                    } == true
                }
                containerName == "Expert ➜ Consumables" -> items.any {
                    it.hoverName.toUnformattedString() == "✔ Consume Brain Food"
                }
                expertGuideTitle.matches(containerName) -> items.any { item ->
                    val name = item.hoverName.toUnformattedString().removePrefix("✔ ").removePrefix("✖ ")
                    name == "Consumables" && item[DataComponents.LORE]?.lines()?.any {
                        it.toUnformattedString().trim() == "✔ Consume Brain Food"
                    } == true
                }
                else -> false
            }

            if (completed) hasBrainFood = true
        }
    }

    fun hasBrainFood(): Boolean {
        return hasBrainFood
    }

    fun hasBloodshotBelt(): Boolean {
        return playerRequisites?.requisites?.get("bloodshot") ?: true
    }

    fun hasWitherImpact(): Boolean {
        return playerRequisites?.requisites?.get("wither_impact") ?: true
    }

    fun hasFrozenBlaze(): Boolean {
        return playerRequisites?.requisites?.get("frozen_blaze") ?: true
    }

    fun hasBobbinTime(minimumLevel: Int): Boolean =
        playerRequisites?.let { it.bobbinTimeLevel >= minimumLevel } ?: true

    fun validatePartyRequirements(party: FishingParty): PartyValidationResult {
        val failures = mutableListOf<PartyValidationResult>()

        if (!meetsFishingRequirements(party)) {
            val level = party.level.coerceIn(0, 50)
            val overflow = party.requiredOverflow()
            val requirement = "Fishing $level" +
                if (level == 50 && overflow > 0) " + ${overflow.compact()} overflow XP" else ""
            failures.add(PartyValidationResult.MissingRequisite("fishing_xp", requirement))
        }

        for (requisite in party.requisites) {
            if (!requisite.value) continue
            when (requisite.id) {
                "bobbin_time" -> {
                    val minimum = requisite.minimumLevel
                    if (minimum == null || minimum !in 3..5 || !hasBobbinTime(minimum)) {
                        failures.add(PartyValidationResult.MissingRequisite("bobbin_time", requisite.toDataOption().label + " on all four armor pieces"))
                    }
                }
                "brain_food" -> if (!hasBrainFood()) failures.add(PartyValidationResult.MissingBrainFood)
                "bloodshot" -> if (!hasBloodshotBelt()) failures.add(PartyValidationResult.MissingRequisite("bloodshot", requisite.name))
                "enderman_9" -> if (!hasEnderman9()) failures.add(PartyValidationResult.MissingRequisite("enderman_9", requisite.name))
                "wither_impact" -> if (!hasWitherImpact()) failures.add(PartyValidationResult.MissingRequisite("wither_impact", requisite.name))
                "frozen_blaze" -> if (!hasFrozenBlaze()) failures.add(PartyValidationResult.MissingRequisite("frozen_blaze", requisite.name))
            }
        }

        return if (failures.isEmpty()) {
            PartyValidationResult.Success
        } else if (failures.size == 1) {
            failures.first()
        } else {
            PartyValidationResult.Invalid(failures)
        }
    }

    fun canCreateParty(party: FishingParty): PartyValidationResult = validatePartyRequirements(party)

    private fun meetsFishingRequirements(party: FishingParty): Boolean {
        if (playerRequisites == null) return true
        val cachedLevelXp = Skills.getTotalXpAtLevel((playerRequisites?.level ?: 0).coerceIn(0, Skills.MAX_LEVEL))
        val fishingXp = maxOf(SkillTracker.getSkillXp(SkillType.FISHING), cachedLevelXp)
        if (fishingXp < Skills.getTotalXpAtLevel(party.level.coerceIn(0, 50))) return false
        return party.level < 50 || fishingXp - Skills.getTotalXpAtLevel(50) >= party.requiredOverflow()
    }

    private fun PartyValidationResult.containsClientOnlyFailure(): Boolean = containsMissingBrainFood()

    fun remainingRefreshCooldown(now: Instant = Clock.System.now()): Duration? {
        val retryAt = nextRefreshTime ?: return null
        return (retryAt - now).coerceAtLeast(Duration.ZERO)
    }

    fun canRefreshFromServer(now: Instant = Clock.System.now()): Boolean =
        remainingRefreshCooldown(now) == Duration.ZERO

    fun shouldDeferValidationToServer(result: PartyValidationResult): Boolean {
        if (result.isSuccess || result.containsClientOnlyFailure()) return false
        return canRefreshFromServer()
    }

    fun shouldDeferJoinValidationToServer(result: PartyValidationResult): Boolean =
        shouldDeferValidationToServer(result)

    fun formatServerErrorMessage(message: String): String {
        val lines = message.split("\n", limit = 2)
        if (lines.size < 2 || !lines[1].startsWith("Your profile ")) return message
        return "${lines[0]}\n${TextColor.GRAY}${lines[1]}"
    }

    internal fun formatCooldown(duration: Duration): String {
        val totalSeconds = ((duration.inWholeMilliseconds + 999L) / 1000L).coerceAtLeast(1L)
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        return when {
            minutes > 0 && seconds > 0 -> "${minutes}m ${seconds}s"
            minutes > 0 -> "${minutes}m"
            else -> "${seconds}s"
        }
    }

    fun canJoinParty(party: FishingParty): PartyValidationResult = validatePartyRequirements(party)
}

