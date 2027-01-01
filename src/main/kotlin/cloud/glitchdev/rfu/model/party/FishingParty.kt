package cloud.glitchdev.rfu.model.party

import cloud.glitchdev.rfu.constants.fishing.FishingIslands
import cloud.glitchdev.rfu.constants.fishing.LiquidTypes
import cloud.glitchdev.rfu.constants.chat.PartyTypes
import cloud.glitchdev.rfu.constants.fishing.SeaCreatures
import cloud.glitchdev.rfu.constants.skyblock.Skills
import cloud.glitchdev.rfu.utils.Party
import cloud.glitchdev.rfu.utils.User
import cloud.glitchdev.rfu.utils.World
import cloud.glitchdev.rfu.model.data.DataOption
import com.google.gson.annotations.SerializedName

data class FishingParty(
    @Transient
    var id: String? = "?",
    var user: String,
    @SerializedName("profile_id")
    var profileId: String? = User.profileId,
    var level: Int,
    var title: String,
    var description: String,
    var liquid: LiquidTypes,
    @SerializedName("fishing_type")
    var fishingType: PartyTypes,
    var island: FishingIslands,
    var requisites: MutableList<Requisite>,
    @SerializedName("sea_creatures")
    var seaCreatures: List<SeaCreatures>,
    var players: Players,
    var overflow: Long? = null
) {
    val isFull: Boolean get() = players.current >= players.max

    fun removeLootingRequirement() {
        requisites.removeAll { it.id == "looting_5" }
    }

    fun requiredOverflow(): Long = overflow
        ?: (Skills.getTotalXpAtLevel(level) - Skills.getTotalXpAtLevel(50)).coerceAtLeast(0)

    fun getRequisite(id: String, name: String): Requisite {
        for (req in requisites) {
            if (req.id == id) return req
        }
        return Requisite(id, name, false)
    }

    fun setRequisite(id: String, name: String, value: Boolean, minimumLevel: Int? = null) {
        val requisite = requisites.find { requisite -> requisite.id == id }

        if (requisite != null) {
            requisite.update(name, value, minimumLevel)
        } else {
            requisites.add(Requisite(id, name, value, minimumLevel))
        }
    }

    fun deepCopy(): FishingParty {
        return this.copy(
            requisites = this.requisites.map { it.copy() }.toMutableList(),
            seaCreatures = this.seaCreatures.toList(),
            players = this.players.copy()
        )
    }

    companion object {
        fun blankParty(): FishingParty {
            val island = World.island ?: FishingIslands.ISLE
            return FishingParty(
                "?",
                User.getUsername(),
                User.profileId,
                0,
                "",
                "",
                island.availableLiquids.getOrNull(0) ?: LiquidTypes.LAVA,
                PartyTypes.REGULAR,
                island,
                mutableListOf(
                    Requisite("has_killer", "Has Killer", false),
                    Requisite("enderman_9", "Enderman 9", false),
                    Requisite("brain_food", "Brain Food", false),
                    Requisite("bloodshot", "Bloodshot", false),
                    Requisite("wither_impact", "Wither Impact", false),
                    Requisite("frozen_blaze", "Frozen Blaze", false),
                ),
                listOf(),
                Players(maxOf(Party.effectiveMemberCount, 1), 6)
            )
        }
    }
}

data class Requisite(
    val id: String,
    var name: String,
    var value: Boolean,
    @SerializedName("minimum_level")
    var minimumLevel: Int? = null
) {
    fun update(name: String = this.name, value: Boolean = this.value, minimumLevel: Int? = this.minimumLevel) {
        this.name = name
        this.value = value
        this.minimumLevel = minimumLevel
    }

    fun toDataOption(): DataOption {
        val label = if (id == "bobbin_time") {
            val numeral = when (minimumLevel) { 3 -> "III"; 4 -> "IV"; 5 -> "V"; else -> "?" }
            "Bobbin' Time $numeral"
        } else name
        return DataOption(id, label)
    }
}

data class Players(
    var current: Int,
    var max: Int
) {
    fun getString(): String {
        return "$current/$max"
    }
}