package cloud.glitchdev.rfu.mixin;

import cloud.glitchdev.rfu.feature.cosmetics.CosmeticsManager;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
//? if <26.4 {
/*import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Scoreboard;
*///?}
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(PlayerTabOverlay.class)
public abstract class PlayerTabOverlayMixin {
    @Unique
    private boolean rfu$extractingRenderState = false;

    @WrapMethod(
        //? if >=26.4 {
        method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V"
        //?} else {
        /*method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;ILnet/minecraft/world/scores/Scoreboard;Lnet/minecraft/world/scores/Objective;)V"
        *///?}
    )
    private void rfu$markTabRender(
        //? if >=26.4 {
        GuiGraphicsExtractor graphics,
        //?} else {
        /*GuiGraphicsExtractor graphics, int width, Scoreboard scoreboard, Objective objective,
        *///?}
        Operation<Void> original
    ) {
        boolean previous = this.rfu$extractingRenderState;
        this.rfu$extractingRenderState = true;
        try {
            //? if >=26.4 {
            original.call(graphics);
            //?} else {
            /*original.call(graphics, width, scoreboard, objective);
            *///?}
        } finally {
            this.rfu$extractingRenderState = previous;
        }
    }

    @ModifyReturnValue(method = "getNameForDisplay", at = @At("RETURN"))
    private Component rfu$styleTabDisplayName(Component original, PlayerInfo playerInfo) {
        if (!this.rfu$extractingRenderState || original == null || playerInfo == null) {
            return original;
        }
        return CosmeticsManager.styleTabName(playerInfo, original);
    }
}