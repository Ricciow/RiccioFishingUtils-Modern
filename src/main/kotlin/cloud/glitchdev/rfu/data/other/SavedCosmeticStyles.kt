package cloud.glitchdev.rfu.data.other

import cloud.glitchdev.rfu.data.other.data.SavedCosmeticStylesEntry
import cloud.glitchdev.rfu.model.cosmetics.CosmeticMode
import cloud.glitchdev.rfu.model.cosmetics.PlayerCosmeticSelection
import java.util.UUID

internal object SavedCosmeticStyles {
    private const val STYLES_KEY = "saved_cosmetic_styles"

    val styles: Map<String, PlayerCosmeticSelection>
        get() = (OtherManager.getField(STYLES_KEY) as? SavedCosmeticStylesEntry)?.styles.orEmpty()

    fun save(draft: PlayerCosmeticSelection) {
        val selection = draft.copy(
            mode = CosmeticMode.CUSTOM,
            presetId = null,
            presetPrefixBadge = false,
            presetSuffixBadge = false
        )
        persist(styles + (UUID.randomUUID().toString() to selection))
    }

    fun delete(id: String) {
        persist(styles - id)
    }

    private fun persist(updated: Map<String, PlayerCosmeticSelection>) {
        OtherManager.setField(STYLES_KEY, SavedCosmeticStylesEntry(updated))
        OtherManager.file.save()
    }
}
