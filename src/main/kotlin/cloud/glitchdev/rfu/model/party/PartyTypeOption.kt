package cloud.glitchdev.rfu.model.party

import cloud.glitchdev.rfu.constants.chat.PartyTypes
import cloud.glitchdev.rfu.constants.fishing.FishingIslands
import cloud.glitchdev.rfu.constants.fishing.LiquidTypes
import cloud.glitchdev.rfu.constants.fishing.SeaCreatureCategory

enum class PartyTypeOption(
    val label: String,
    val fishingType: PartyTypes,
    val creationLabel: String = label,
    val description: String
) {
    LAVA("Lava", PartyTypes.REGULAR, "Normal Lava", "Regular lava fishing"),
    WATER("Water", PartyTypes.REGULAR, "Normal Water", "Regular water fishing"),
    HOTSPOT("Hotspot", PartyTypes.HOTSPOT, "Hotspot", "Hotspot fishing (lava or water)"),
    TREASURE("Treasure", PartyTypes.TREASURE, "Treasure", "Treasure fishing"),
    TROPHY("Trophy", PartyTypes.TROPHY, "Trophy", "Trophy fishing");

    fun liquidFor(island: FishingIslands): LiquidTypes? = when (this) {
        LAVA -> LiquidTypes.LAVA.takeIf { it in island.availableLiquids }
        WATER -> LiquidTypes.WATER.takeIf { it in island.availableLiquids }
        HOTSPOT -> when (island) {
            in SeaCreatureCategory.HOTSPOT_LAVA.islands -> LiquidTypes.LAVA
            in SeaCreatureCategory.HOTSPOT_WATER.islands -> LiquidTypes.WATER
            else -> null
        }
        TREASURE -> if (LiquidTypes.WATER in island.availableLiquids) LiquidTypes.WATER else LiquidTypes.LAVA
        TROPHY -> when (island) {
            FishingIslands.ISLE -> LiquidTypes.LAVA
            FishingIslands.ATOLL -> LiquidTypes.WATER
            else -> null
        }
    }

    companion object {
        fun from(fishingType: PartyTypes, liquid: LiquidTypes): PartyTypeOption = when (fishingType) {
            PartyTypes.HOTSPOT -> HOTSPOT
            PartyTypes.TREASURE -> TREASURE
            PartyTypes.TROPHY -> TROPHY
            else -> if (liquid == LiquidTypes.LAVA) LAVA else WATER
        }
    }
}
