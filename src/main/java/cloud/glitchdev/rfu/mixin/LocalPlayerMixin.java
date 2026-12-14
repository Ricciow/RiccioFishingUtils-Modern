package cloud.glitchdev.rfu.mixin;

import cloud.glitchdev.rfu.events.managers.render.WaterVisionFluidEventManager;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.material.Fluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LocalPlayer.class)
public class LocalPlayerMixin {
    @WrapOperation(method = {"aiStep", "getWaterVision"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;isEyeInFluid(Lnet/minecraft/tags/TagKey;)Z", ordinal = 0))
    private boolean rfu$waterVisionFluid(LocalPlayer player, TagKey<Fluid> type, Operation<Boolean> original) {
        WaterVisionFluidEventManager.WaterVisionFluidContext context = new WaterVisionFluidEventManager.WaterVisionFluidContext(
                player, original.call(player, type));
        WaterVisionFluidEventManager.INSTANCE.getRunTasks().invoke(context);
        return context.getSubmerged();
    }
}