package cloud.glitchdev.rfu.constants.fishing

import net.minecraft.resources.Identifier
import net.minecraft.sounds.SoundEvents

enum class AnnoyingSound(
    val displayName: String,
    val island: FishingIslands? = null,
) {
    GHAST_CRIES("Ghast Cries (Bayou)", FishingIslands.BAYOU),
    ELDER_GUARDIAN("Elder Guardian (Isle)", FishingIslands.ISLE),
    TOTEM_ACTIVATION("Totem Activation (Jerry)", FishingIslands.JERRY),
    JADE_DRAGON("Jade Dragon (Galatea)", FishingIslands.MOONGLADE_MARSH),
    PLAYER_DAMAGE("Player Damage");

    fun matches(soundId: Identifier, currentIsland: FishingIslands?): Boolean {
        if (island != null && currentIsland != island) return false
        return when (this) {
            GHAST_CRIES -> soundId == SoundEvents.GHAST_AMBIENT.location()
            ELDER_GUARDIAN -> soundId == SoundEvents.ELDER_GUARDIAN_AMBIENT.location()
                || soundId == SoundEvents.ELDER_GUARDIAN_AMBIENT_LAND.location()
            TOTEM_ACTIVATION -> soundId == SoundEvents.TOTEM_USE.location()
            JADE_DRAGON -> soundId == SoundEvents.ENDER_DRAGON_GROWL.location()
                || soundId == SoundEvents.ENDER_DRAGON_FLAP.location()
            PLAYER_DAMAGE -> soundId == SoundEvents.PLAYER_HURT.location()
                || soundId == SoundEvents.PLAYER_HURT_DROWN.location()
                || soundId == SoundEvents.PLAYER_HURT_FREEZE.location()
                || soundId == SoundEvents.PLAYER_HURT_ON_FIRE.location()
                || soundId == SoundEvents.PLAYER_HURT_SWEET_BERRY_BUSH.location()
        }
    }

    override fun toString(): String = displayName
}
