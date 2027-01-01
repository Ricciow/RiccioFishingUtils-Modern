package cloud.glitchdev.rfu.constants.fishing
import cloud.glitchdev.rfu.constants.skyblock.Rarity

interface IRareDrop {
    val displayName: String
    val rarity: Rarity
    val source: DropSource
    val relatedScs: List<SeaCreatures>
        get() = emptyList()
    val tracksCount: Boolean
        get() = source != DropSource.OTHER
}
