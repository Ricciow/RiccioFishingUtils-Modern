package cloud.glitchdev.rfu.utils.network

sealed interface CachePolicy {
    data object None : CachePolicy

    data class Memory(val storeBody: Boolean = true) : CachePolicy

    data class Persistent(
        val variant: String? = null,
        val storeBody: Boolean = true
    ) : CachePolicy
}
