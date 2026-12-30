package cloud.glitchdev.rfu.constants.fishing

import cloud.glitchdev.rfu.constants.text.TextColor
import cloud.glitchdev.rfu.utils.dsl.removeFormatting
import cloud.glitchdev.rfu.utils.dsl.toUnformattedString
import net.minecraft.world.item.ItemStack

enum class TreasureDrop(
    val displayName: String,
    val category: Category
) {
    // General water treasures
    COINS("Coins", Category.GENERAL),
    RAW_COD("Raw Cod", Category.GENERAL),
    RAW_SALMON("Raw Salmon", Category.GENERAL),
    TROPICAL_FISH("Tropical Fish", Category.GENERAL),
    PUFFERFISH("Pufferfish", Category.GENERAL),
    CLAY_BALL("Clay Ball", Category.GENERAL),
    SPONGE("Sponge", Category.GENERAL),
    PRISMARINE_SHARD("Prismarine Shard", Category.GENERAL),
    PRISMARINE_CRYSTALS("Prismarine Crystals", Category.GENERAL),
    GRAND_EXP_BOTTLE("Grand Experience Bottle", Category.GENERAL),
    ENCHANTED_RAW_COD("Enchanted Raw Cod", Category.GENERAL),
    ENCHANTED_RAW_SALMON("Enchanted Raw Salmon", Category.GENERAL),
    ENCHANTED_TROPICAL_FISH("Enchanted Tropical Fish", Category.GENERAL),
    ENCHANTED_PUFFERFISH("Enchanted Pufferfish", Category.GENERAL),
    ENCHANTED_CLAY_BALL("Enchanted Clay Ball", Category.GENERAL),
    ENCHANTED_SPONGE("Enchanted Sponge", Category.GENERAL),
    ENCHANTED_WET_SPONGE("Enchanted Wet Sponge", Category.GENERAL),
    TITANIC_EXP_BOTTLE("Titanic Experience Bottle", Category.GENERAL),
    WATER_ORB("Water Orb", Category.GENERAL),
    WET_BOOK("Wet Book", Category.GENERAL),
    TREASURE_DYE("Treasure Dye", Category.GENERAL),

    // Backwater Bayou treasures & junk
    ENCHANTED_LILY_PAD("Enchanted Lily Pad", Category.BACKWATER_BAYOU),
    RUSTY_COIN("Rusty Coin", Category.BACKWATER_BAYOU),
    BUSTED_BELT_BUCKLE("Busted Belt Buckle", Category.BACKWATER_BAYOU),
    OLD_LEATHER_BOOT("Old Leather Boot", Category.BACKWATER_BAYOU),
    MOBY_DUCK("Moby-Duck", Category.BACKWATER_BAYOU),

    // Lotus Atoll treasures
    SILVER_LOTUS("Silver Lotus", Category.LOTUS_ATOLL),

    // Jerry's Workshop / Winter Island treasures
    PACKED_ICE("Packed Ice", Category.WINTER),
    HUNK_OF_ICE("Hunk of Ice", Category.WINTER),
    HUNK_OF_BLUE_ICE("Hunk of Blue Ice", Category.WINTER),
    ENCHANTED_ICE("Enchanted Ice", Category.WINTER),
    ENCHANTED_PACKED_ICE("Enchanted Packed Ice", Category.WINTER),
    ENCHANTED_SNOW_BLOCK("Enchanted Snow Block", Category.WINTER),
    ICE_ESSENCE("Ice Essence", Category.WINTER),
    WHITE_GIFT("White Gift", Category.WINTER),
    GREEN_GIFT("Green Gift", Category.WINTER),
    RED_GIFT("Red Gift", Category.WINTER),
    WINTER_WATER_ORB("Winter Water Orb", Category.WINTER),
    FLAKE_THE_FISH("Flake the Fish", Category.WINTER),

    // Galatea (Moonglade Marsh & Torrhus Canyon) treasures
    FLEXBONE("Flexbone", Category.GALATEA),
    FIG_LOG("Fig Log", Category.GALATEA),
    MANGROVE_LOG("Mangrove Log", Category.GALATEA),
    ENCHANTED_FIG_LOG("Enchanted Fig Log", Category.GALATEA),
    ENCHANTED_MANGROVE_LOG("Enchanted Mangrove Log", Category.GALATEA),
    SWAMP_THE_FISH("Swamp the Fish", Category.GALATEA),
    ENCHANTED_RUBY_VEILSHROOM("Enchanted Ruby Veilshroom", Category.GALATEA),
    ENCHANTED_HELIX_LOG("Enchanted Helix Log", Category.GALATEA),
    HELIXIS("Helixis", Category.GALATEA),
    FISH_THE_FISH("Fish the Fish", Category.GALATEA),

    // Dwarven Mines treasures
    TREASURITE("Treasurite", Category.DWARVEN_MINES),
    SPECKLED_TEACUP("Speckled Teacup", Category.DWARVEN_MINES),

    // Crimson Isle / Lava fishing treasures
    SILVER_MAGMAFISH("Silver Magmafish", Category.CRIMSON_ISLE),
    SULPHUR("Sulphur", Category.CRIMSON_ISLE),
    ENCHANTED_SULPHUR("Enchanted Sulphur", Category.CRIMSON_ISLE),
    ENCHANTED_RED_SAND("Enchanted Red Sand", Category.CRIMSON_ISLE),
    ENCHANTED_MYCELIUM("Enchanted Mycelium", Category.CRIMSON_ISLE),
    ENCHANTED_NETHER_QUARTZ("Enchanted Nether Quartz", Category.CRIMSON_ISLE),
    ENCHANTED_GLOWSTONE_DUST("Enchanted Glowstone Dust", Category.CRIMSON_ISLE),
    GAZING_PEARL("Gazing Pearl", Category.CRIMSON_ISLE),
    TENTACLE_MEAT("Tentacle Meat", Category.CRIMSON_ISLE),
    FLAMES("Flames", Category.CRIMSON_ISLE),
    ENCHANTED_MAGMA_CREAM("Enchanted Magma Cream", Category.CRIMSON_ISLE),
    WHIPPED_MAGMA_CREAM("Whipped Magma Cream", Category.CRIMSON_ISLE),
    ENCHANTED_BLAZE_POWDER("Enchanted Blaze Powder", Category.CRIMSON_ISLE),
    ENCHANTED_BLAZE_ROD("Enchanted Blaze Rod", Category.CRIMSON_ISLE),
    ENCHANTED_NETHER_WART("Enchanted Nether Wart", Category.CRIMSON_ISLE),
    ENCHANTED_COAL("Enchanted Coal", Category.CRIMSON_ISLE),
    LAVA_SHELL("Lava Shell", Category.CRIMSON_ISLE),
    LUMINO_FIBER("Lumino Fiber", Category.CRIMSON_ISLE),
    LEATHER_CLOTH("Leather Cloth", Category.CRIMSON_ISLE),
    SPELL_POWDER("Spell Powder", Category.CRIMSON_ISLE),
    HALLOWED_SKULL("Hallowed Skull", Category.CRIMSON_ISLE),
    REKINDLED_EMBER_FRAGMENT("Rekindled Ember Fragment", Category.CRIMSON_ISLE),
    NETHER_STAR("Nether Star", Category.CRIMSON_ISLE),
    HEAVY_PEARL("Heavy Pearl", Category.CRIMSON_ISLE),
    LAVA_WATER_ORB("Lava Water Orb", Category.CRIMSON_ISLE),
    KUUDRA_KEY("Kuudra Key", Category.CRIMSON_ISLE),
    HOT_KUUDRA_KEY("Hot Kuudra Key", Category.CRIMSON_ISLE),
    BURNING_KUUDRA_KEY("Burning Kuudra Key", Category.CRIMSON_ISLE),
    FIERY_KUUDRA_KEY("Fiery Kuudra Key", Category.CRIMSON_ISLE),
    INFERNAL_KUUDRA_KEY("Infernal Kuudra Key", Category.CRIMSON_ISLE),

    // Fairy Pond treasures
    FAIRYS_FEDORA("Fairy's Fedora", Category.FAIRY_POND),
    FAIRYS_POLO("Fairy's Polo", Category.FAIRY_POND),
    FAIRYS_TROUSERS("Fairy's Trousers", Category.FAIRY_POND),
    FAIRYS_GALOSHES("Fairy's Galoshes", Category.FAIRY_POND),

    // Event treasures (Year of the Seal)
    BOUNCY_BEACH_BALL("Bouncy Beach Ball", Category.EVENT),
    GIANT_BOUNCY_BEACH_BALL("Giant Bouncy Beach Ball", Category.EVENT),

    // Attribute shards
    COD_SHARD("Cod Shard", Category.SHARDS),
    VERDANT_SHARD("Verdant Shard", Category.SHARDS),
    AZURE_SHARD("Azure Shard", Category.SHARDS),
    SALMON_SHARD("Salmon Shard", Category.SHARDS),
    PIRANHA_SHARD("Piranha Shard", Category.SHARDS),
    EEL_SHARD("Eel Shard", Category.SHARDS),
    SEPIALOT_SHARD("Sepialot Shard", Category.SHARDS),
    STINGRAY_SHARD("Stingray Shard", Category.SHARDS),
    WATER_SNAKE_SHARD("Water Snake Shard", Category.SHARDS),
    SOLAR_SHARD("Solar Shard", Category.SHARDS),
    EMBER_SHARD("Ember Shard", Category.SHARDS),
    GOLDOLOT_SHARD("Goldolot Shard", Category.SHARDS),
    GIANT_WATER_BUG_SHARD("Giant Water Bug Shard", Category.SHARDS),
    ABYSSAL_LANTERNFISH_SHARD("Abyssal Lanternfish Shard", Category.SHARDS),
    SILENTDEPTH_SHARD("Silentdepth Shard", Category.SHARDS),
    INFERNO_KOI_SHARD("Inferno Koi Shard", Category.SHARDS),
    SHINYFISH_SHARD("Shinyfish Shard", Category.SHARDS),

    // Stereo Pants music discs
    MUSIC_DISC_13("Music Disc - 13", Category.MUSIC_DISCS),
    MUSIC_DISC_CAT("Music Disc - Cat", Category.MUSIC_DISCS),
    MUSIC_DISC_BLOCKS("Music Disc - Blocks", Category.MUSIC_DISCS),
    MUSIC_DISC_CHIRP("Music Disc - Chirp", Category.MUSIC_DISCS),
    MUSIC_DISC_FAR("Music Disc - Far", Category.MUSIC_DISCS),
    MUSIC_DISC_MALL("Music Disc - Mall", Category.MUSIC_DISCS),
    MUSIC_DISC_MELLOHI("Music Disc - Mellohi", Category.MUSIC_DISCS),
    MUSIC_DISC_STAL("Music Disc - Stal", Category.MUSIC_DISCS),
    MUSIC_DISC_STRAD("Music Disc - Strad", Category.MUSIC_DISCS),
    MUSIC_DISC_WARD("Music Disc - Ward", Category.MUSIC_DISCS),
    MUSIC_DISC_11("Music Disc - 11", Category.MUSIC_DISCS),
    MUSIC_DISC_WAIT("Music Disc - Wait", Category.MUSIC_DISCS);

    enum class Category(val displayName: String, val color: TextColor) {
        GENERAL("General", TextColor.WHITE),
        BACKWATER_BAYOU("Backwater Bayou", TextColor.DARK_GREEN),
        FAIRY_POND("Fairy Pond", TextColor.MAGENTA),
        WINTER("Jerry's Workshop", TextColor.WHITE),
        GALATEA("Galatea", TextColor.DARK_GREEN),
        DWARVEN_MINES("Dwarven Mines", TextColor.DARK_GREEN),
        CRIMSON_ISLE("Crimson Isle", TextColor.LIGHT_RED),
        LOTUS_ATOLL("Lotus Atoll", TextColor.MAGENTA),
        EVENT("Year of the Seal", TextColor.LIGHT_BLUE),
        SHARDS("Attribute Shards", TextColor.AQUAMARINE),
        MUSIC_DISCS("Music Discs", TextColor.PURPLE)
    }

    companion object {
        private val coinsRegex = Regex("""^[\d,]+\s+Coins?$""", RegexOption.IGNORE_CASE)

        private val byName: Map<String, TreasureDrop> =
            TreasureDrop.entries.associateBy { it.displayName.lowercase() }

        fun fromItem(item: ItemStack): TreasureDrop? {
            if (item.isEmpty) return null
            return fromName(item.hoverName.toUnformattedString())
        }

        fun fromName(rawName: String): TreasureDrop? {
            val cleaned = rawName.removeFormatting().trim()
            if (cleaned.isEmpty()) return null

            val lower = cleaned.lowercase()
            if (lower == "coins" || coinsRegex.matches(cleaned)) return COINS

            return byName[lower]
        }
    }
}
