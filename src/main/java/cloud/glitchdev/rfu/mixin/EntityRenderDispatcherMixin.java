package cloud.glitchdev.rfu.mixin;

import cloud.glitchdev.rfu.events.managers.render.EntityRenderEvents;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityRenderDispatcher.class)
public class EntityRenderDispatcherMixin {
    @Inject(
            method = "shouldRender",
            at = @At("RETURN"),
            cancellable = true
    )
    private <E extends Entity> void onShouldRender(
            E entity,
            Frustum culler,
            double camX,
            double camY,
            double camZ,
            //? if >=26.3 {
            float partialTicks,
            //?}
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (!cir.getReturnValueZ()) return;
        if (!EntityRenderEvents.INSTANCE.shouldRender(entity, culler)) {
            cir.setReturnValue(false);
        }
    }
}