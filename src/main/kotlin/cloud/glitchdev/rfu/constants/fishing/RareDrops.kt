package cloud.glitchdev.rfu.constants.fishing
import cloud.glitchdev.rfu.constants.skyblock.Rarity

enum class RareDrops(
    val dropName : String,
    override val rarity: Rarity,
    val relatedScNames : List<String> = listOf(),
    val overrideRegex : String? = null,
    override val displayName: String = dropName,
    override val source: DropSource = DropSource.SEA_CREATURE
) : IRareDrop {
    //Drops
    CHAIN_END_TIMES("Chain of the End Times", Rarity.LEGENDARY, listOf("Ragnarok")),
    BRIMSTONE_HANDLE("Brimstone Handle", Rarity.EPIC, listOf("Ragnarok")),
    BURNT_TEXTS("Burnt Texts", Rarity.LEGENDARY, listOf("Ragnarok")),
    RADIOACTIVE_VIAL("Radioactive Vial", Rarity.MYTHIC, listOf("Lord Jawbus")),
    OCTOPUS_TENDRIL("Octopus Tendril", Rarity.LEGENDARY, listOf("Blue Ringed Octopus")),
    TROUBLED_BUBBLE("Troubled Bubble", Rarity.LEGENDARY, listOf("Wiki Tiki")),
    TIKI_MASK("Tiki Mask", Rarity.LEGENDARY, listOf("Wiki Tiki")),
    TITANOBOA_SHED("Titanoboa Shed", Rarity.LEGENDARY, listOf("Titanoboa")),
    SNAKE_EYES("Snake Eyes", Rarity.LEGENDARY, listOf("Titanoboa")),
    LUCKY_CLOVER_CORE("Lucky Clover Core", Rarity.EPIC, listOf("Carrot King")),
    VIBRANT_CORAL("Vibrant Coral", Rarity.LEGENDARY, listOf("Nessie")),
    MOUND_OF_SEAGRASS("Mound of Seagrass", Rarity.EPIC, listOf("Nessie")),
    FLASH_BOOK("Enchanted Book (Flash I)", Rarity.COMMON, listOf("Thunder"), """Enchanted Book \(Flash (?:1|I)\)""", "Flash"),
    DEEP_SEA_ORB("Deep Sea Orb", Rarity.EPIC, listOf("Grim Reaper", "Phantom Fisher", "Werewolf")),
    TRUE_ICE("True Ice", Rarity.LEGENDARY, listOf("Yeti")),
    BABY_YETI_PET("Baby Yeti Pet", Rarity.COMMON, listOf("Yeti")),
    MEGALODON_PET("Megalodon Pet", Rarity.COMMON, listOf("Great White Shark")),
    PRINCE_CROWN_JEWEL("Prince's Crown Jewel", Rarity.LEGENDARY, listOf("Frog Prince"), displayName = "Crown Jewel"),
    SEVERED_PINCER("Severed Pincer", Rarity.LEGENDARY, listOf("Fiery Scuttler")),
    SCUTTLER_SHELL("Scuttler Shell", Rarity.MYTHIC, listOf("Fiery Scuttler")),
    PYROCLASM_BOOK("Enchanted Book (Pyroclasm VI)", Rarity.COMMON, listOf("Magma Pillar"), """Enchanted Book \(Pyroclasm (?:6|VI)\)""", "Pyroclasm"),
    REINFORCED_NETTING("Reinforced Netting", Rarity.LEGENDARY, listOf("Giant Isopod")),
    ISOPOD_HUSK("Isopod Husk", Rarity.EPIC, listOf("Giant Isopod")),
    DISTANT_ECHO("Distant Echo", Rarity.LEGENDARY, listOf("Silkbreeze")),
    WATER_HYACINTH("Water Hyacinth", Rarity.LEGENDARY, listOf("Torrid")),
    PISCARY_BOOK("Enchanted Book (Piscary VI)", Rarity.COMMON, listOf("Abyssal Miner"), """Enchanted Book \(Piscary (?:6|VI)\)""", "Piscary"),
    MAGMA_CORE("Magma Core", Rarity.RARE, listOf("Lava Pigman"));

    override val relatedScs: List<SeaCreatures>
        get() = relatedScNames.mapNotNull { SeaCreatures.get(it) }

    override fun toString(): String {
        return dropName
    }

    companion object {
        fun getRelatedDrop(name : String) : RareDrops? {
            return RareDrops.entries.find { it.dropName == name || it.overrideRegex?.toRegex()?.matches(name) ?: false}
        }
    }
}
