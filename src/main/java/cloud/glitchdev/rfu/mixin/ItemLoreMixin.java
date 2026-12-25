package cloud.glitchdev.rfu.mixin;

import cloud.glitchdev.rfu.feature.cosmetics.ItemLoreCosmetics;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.component.ItemLore;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;
import java.util.function.Consumer;

@Mixin(ItemLore.class)
public abstract class ItemLoreMixin {
    @WrapOperation(
        method = "addToTooltip",
        at = @At(value = "INVOKE", target = "Ljava/util/List;forEach(Ljava/util/function/Consumer;)V")
    )
    private void rfu$styleLorePlayerNames(
        List<Component> lines,
        Consumer<Component> output,
        Operation<Void> original,
        @Local(argsOnly = true, name = "components") DataComponentGetter item
    ) {
        original.call(ItemLoreCosmetics.styleLoreLines(lines, item), output);
    }
}
