package cloud.glitchdev.rfu.mixin.screen;

import cloud.glitchdev.rfu.feature.other.EmojiFeature;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.font.TextFieldHelper;
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

@Mixin(AbstractSignEditScreen.class)
public class AbstractSignEditScreenMixin {
    //? if >=26.3 {
    @WrapOperation(
        method = "<init>(Lnet/minecraft/world/level/block/entity/SignBlockEntity;Lnet/minecraft/world/level/block/entity/SignTextSlot;ZLnet/minecraft/network/chat/Component;)V",
        at = @At(value = "NEW", target = "net/minecraft/client/gui/font/TextFieldHelper")
    )
    //?} else {
    /*@WrapOperation(
        method = "init",
        at = @At(value = "NEW", target = "net/minecraft/client/gui/font/TextFieldHelper")
    )
    *///?}
    private TextFieldHelper rfu$enforceVanillaSignLineWidth(
        Supplier<String> getMessageFn,
        Consumer<String> setMessageFn,
        Supplier<String> getClipboardFn,
        Consumer<String> setClipboardFn,
        Predicate<String> stringValidator,
        Operation<TextFieldHelper> original
    ) {
        return original.call(
            getMessageFn,
            setMessageFn,
            getClipboardFn,
            setClipboardFn,
            (Predicate<String>) text -> EmojiFeature.measureRawText(() -> stringValidator.test(text))
        );
    }
}
