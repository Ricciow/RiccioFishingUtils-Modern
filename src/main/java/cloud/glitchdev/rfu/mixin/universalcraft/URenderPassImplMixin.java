package cloud.glitchdev.rfu.mixin.universalcraft;

import cloud.glitchdev.rfu.access.URenderPassAccess;
import com.mojang.blaze3d.systems.RenderSystem;
//~ if >=26.3 'com.mojang.blaze3d.systems.RenderPass' -> 'com.mojang.renderpearl.api.commands.RenderPass' {
import com.mojang.renderpearl.api.commands.RenderPass;
//~}
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(targets = "gg.essential.universal.render.URenderPassImpl", remap = false)
public class URenderPassImplMixin implements URenderPassAccess {
    @Shadow @Final private RenderPass mc;

    @Override
    public void rfu$bindDefaultUniforms() {
        RenderSystem.bindDefaultUniforms(this.mc);
    }
}
