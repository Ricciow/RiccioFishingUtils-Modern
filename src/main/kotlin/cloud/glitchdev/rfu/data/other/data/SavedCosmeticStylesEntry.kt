package cloud.glitchdev.rfu.data.other.data

import cloud.glitchdev.rfu.model.cosmetics.PlayerCosmeticSelection

internal data class SavedCosmeticStylesEntry(
    val styles: Map<String, PlayerCosmeticSelection> = emptyMap()
) : Entry
