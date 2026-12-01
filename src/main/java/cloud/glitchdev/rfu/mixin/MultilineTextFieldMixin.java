package cloud.glitchdev.rfu.mixin;

import cloud.glitchdev.rfu.feature.other.EmojiFeature;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.StringSplitter;
import net.minecraft.client.gui.components.MultilineTextField;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

@Mixin(MultilineTextField.class)
public class MultilineTextFieldMixin {
    @WrapOperation(
        method = "overflowsLineLimit",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/StringSplitter;splitLines(Ljava/lang/String;ILnet/minecraft/network/chat/Style;)Ljava/util/List;"
        )
    )
    private List<FormattedText> rfu$enforceVanillaMultilineLineLimit(
        StringSplitter splitter,
        String input,
        int maxWidth,
        Style style,
        Operation<List<FormattedText>> original
    ) {
        return EmojiFeature.measureRawText(() -> original.call(splitter, input, maxWidth, style));
    }
}
