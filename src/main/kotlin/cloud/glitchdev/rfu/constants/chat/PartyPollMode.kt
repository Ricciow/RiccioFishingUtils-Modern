package cloud.glitchdev.rfu.constants.chat

enum class PartyPollMode(val displayName: String) {
    PREFER_HYPIXEL("Prefer Hypixel"),
    PREFER_RFU("Prefer RFU");

    override fun toString(): String = displayName
}
