package cloud.glitchdev.rfu.constants.chat

enum class PartyJoinRequestMode(val displayName: String) {
    MANUAL("Manual"),
    AUTO_ACCEPT("Auto Accept"),
    PARTY_POLL("Party Poll");

    override fun toString(): String = displayName
}
