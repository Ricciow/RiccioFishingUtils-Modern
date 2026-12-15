package cloud.glitchdev.rfu.mixin.screen;

import cloud.glitchdev.rfu.feature.other.EmojiFeature;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.screens.inventory.AbstractSignEditScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

//? if >=26.4 {
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.EditBox;

@Mixin(EditBox.class)
public class AbstractSignEditScreenMixin {
    @WrapOperation(method = "canChangeValueTo", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Font;width(Ljava/lang/String;)I"))
    private int rfu$enforceVanillaSignLineWidth(Font font, String str, Operation<Integer> original) {
        if (Minecraft.getInstance().gui.screen() instanceof AbstractSignEditScreen) {
            return EmojiFeature.measureRawText(() -> original.call(font, str));
        }
        return original.call(font, str);
    }
}
//?} else {
/*import net.minecraft.client.gui.font.TextFieldHelper;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;

@Mixin(AbstractSignEditScreen.class)
public class AbstractSignEditScreenMixin {
*///?}
    //? if >=26.3 <26.4 {
    /*@WrapOperation(
        method = "<init>(Lnet/minecraft/world/level/block/entity/SignBlockEntity;Lnet/minecraft/world/level/block/entity/SignTextSlot;ZLnet/minecraft/network/chat/Component;)V",
        at = @At(value = "NEW", target = "net/minecraft/client/gui/font/TextFieldHelper")
    )
    *///?} elif <26.3 {
    /*@WrapOperation(
        method = "init",
        at = @At(value = "NEW", target = "net/minecraft/client/gui/font/TextFieldHelper")
    )
    *///?}
    //? if <26.4 {
    /*private TextFieldHelper rfu$enforceVanillaSignLineWidth(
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
*///?}
