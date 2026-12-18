package cloud.glitchdev.rfu.mixin;

import cloud.glitchdev.rfu.feature.cosmetics.CosmeticsManager;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(PlayerTabOverlay.class)
public abstract class PlayerTabOverlayMixin {
    @ModifyReturnValue(method = "getNameForDisplay", at = @At("RETURN"))
    private Component rfu$styleTabDisplayName(Component original, PlayerInfo playerInfo) {
        if (original == null || playerInfo == null) {
            return original;
        }
        return CosmeticsManager.styleTabName(playerInfo, original);
    }
}