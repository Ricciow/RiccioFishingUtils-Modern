package cloud.glitchdev.rfu.constants.skyblock
import cloud.glitchdev.rfu.constants.fishing.DropSource
import cloud.glitchdev.rfu.constants.fishing.IRareDrop
import cloud.glitchdev.rfu.constants.fishing.LiquidTypes
import cloud.glitchdev.rfu.constants.fishing.SeaCreatureCategory
import cloud.glitchdev.rfu.constants.fishing.SeaCreatures

enum class Dyes(
    val dyeName: String,
    val hex: String,
    val relatedScNames: List<String> = listOf(),
    override val rarity: Rarity = Rarity.LEGENDARY,
    override val source: DropSource = DropSource.OTHER
) : IRareDrop {
    AQUAMARINE("Aquamarine Dye", "7FFFD4", listOf("WATER_LIQUID"), source = DropSource.SEA_CREATURE),
    ARCHFIEND("Archfiend Dye", "B80036"),
    BINGO_BLUE("Bingo Blue Dye", "002FA7"),
    BONE("Bone Dye", "E3DAC9"),
    BRICK_RED("Brick Red Dye", "CB4154"),
    BYZANTIUM("Byzantium Dye", "702963"),
    CARMINE("Carmine Dye", "960018", listOf("LAVA_LIQUID"), source = DropSource.SEA_CREATURE),
    CELADON("Celadon Dye", "ACE1AF"),
    CELESTE("Celeste Dye", "B2FFFF"),
    CHOCOLATE("Chocolate Dye", "7B3F00", rarity = Rarity.EPIC),
    COPPER("Copper Dye", "B87333"),
    CYCLAMEN("Cyclamen Dye", "F56FA1"),
    DARK_PURPLE("Dark Purple Dye", "301934"),
    DUNG("Dung Dye", "4F2A2A"),
    EMERALD("Emerald Dye", "50C878"),
    FLAME("Flame Dye", "E25822"),
    FOSSIL("Fossil Dye", "866F12"),
    FROSTBITTEN("Frostbitten Dye", "09D8EB"),
    HOLLY("Holly Dye", "3C6746", rarity = Rarity.EPIC),
    ICEBERG("Iceberg Dye", "71A6D2", listOf("WINTER_CATEGORY"), source = DropSource.SEA_CREATURE),
    JADE("Jade Dye", "00A86B"),
    LIVID("Livid Dye", "CEB7AA"),
    MANGO("Mango Dye", "FDBE02"),
    MATCHA("Matcha Dye", "74A12E"),
    MIDNIGHT("Midnight Dye", "50216C", listOf("SPOOKY_CATEGORY"), source = DropSource.SEA_CREATURE),
    MOCHA("Mocha Dye", "967969"),
    MYTHOLOGICAL("Mythological Dye", "6F6F0C"),
    NADESHIKO("Nadeshiko Dye", "F6ADC6"),
    NECRON("Necron Dye", "E7413C", rarity = Rarity.EPIC),
    NYANZA("Nyanza Dye", "E9FFDB"),
    PEARLESCENT("Pearlescent Dye", "115555"),
    PELT("Pelt Dye", "50414C"),
    PERIWINKLE("Periwinkle Dye", "CCCCFF"),
    PURE_BLACK("Pure Black Dye", "000000", rarity = Rarity.EPIC),
    PURE_BLUE("Pure Blue Dye", "0013FF"),
    PURE_WHITE("Pure White Dye", "FFFFFF", rarity = Rarity.EPIC),
    PURE_YELLOW("Pure Yellow Dye", "FFF700"),
    SANGRIA("Sangria Dye", "D40808"),
    SECRET("Secret Dye", "7D7D7D"),
    TENTACLE("Tentacle Dye", "324D6C"),
    TREASURE("Treasure Dye", "FCD12A", source = DropSource.TREASURE),
    WILD_STRAWBERRY("Wild Strawberry Dye", "FF43A4");

    override val displayName: String get() = dyeName

    override val relatedScs: List<SeaCreatures>
        get() = when {
            relatedScNames.contains("WATER_LIQUID") -> SeaCreatures.entries.filter { it.liquidType == LiquidTypes.WATER }
            relatedScNames.contains("LAVA_LIQUID") -> SeaCreatures.entries.filter { it.liquidType == LiquidTypes.LAVA }
            relatedScNames.contains("WINTER_CATEGORY") -> SeaCreatures.entries.filter { it.category.id == SeaCreatureCategory.WINTER }
            relatedScNames.contains("SPOOKY_CATEGORY") -> SeaCreatures.entries.filter { it.category.id == SeaCreatureCategory.SPOOKY }
            else -> relatedScNames.mapNotNull { SeaCreatures.get(it) }
        }

    override fun toString(): String {
        return dyeName
    }

    companion object {
        fun getRelatedDye(dye : String) : Dyes? {
            return entries.find { it.dyeName == dye }
        }
    }
}
