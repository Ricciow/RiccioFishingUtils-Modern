package cloud.glitchdev.rfu.mixin;

import cloud.glitchdev.rfu.feature.cosmetics.ChatCosmetics;
import cloud.glitchdev.rfu.feature.other.EmojiFeature;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import net.minecraft.client.gui.Font;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Font.class)
public class FontMixin {
    @Inject(method = "prepareText(Ljava/lang/String;FFIZI)Lnet/minecraft/client/gui/Font$PreparedText;", at = @At("HEAD"), cancellable = true)
    private void rfu$prepareSpriteText(String text, float x, float y, int originalColor, boolean drawShadow, int backgroundColor, CallbackInfoReturnable<Font.PreparedText> cir) {
        FormattedText replaced = EmojiFeature.replaceEmojisInStringAsText(text);
        if (replaced != null) {
            FormattedCharSequence sequence = Language.getInstance().getVisualOrder(replaced);
            cir.setReturnValue(((Font) (Object) this).prepareText(sequence, x, y, originalColor, drawShadow, false, backgroundColor));
        }
    }

    @Inject(
        method = "prepareText(Lnet/minecraft/util/FormattedCharSequence;FFIZZI)Lnet/minecraft/client/gui/Font$PreparedText;",
        at = @At("HEAD"),
        order = 500
    )
    private void rfu$detectChatLine(
        FormattedCharSequence text,
        float x,
        float y,
        int originalColor,
        boolean drawShadow,
        boolean includeEmpty,
        int backgroundColor,
        CallbackInfoReturnable<Font.PreparedText> cir,
        @Share("rfu$isChatLine") LocalBooleanRef isChatLine,
        @Share("rfu$isChatBodyLine") LocalBooleanRef isChatBodyLine
    ) {
        boolean tracked = text != null && ChatCosmetics.isTrackedLine(text);
        isChatLine.set(tracked);
        isChatBodyLine.set(tracked && ChatCosmetics.isBodyContinuation(text));
    }

    @ModifyVariable(
        method = "prepareText(Lnet/minecraft/util/FormattedCharSequence;FFIZZI)Lnet/minecraft/client/gui/Font$PreparedText;",
        at = @At("HEAD"),
        argsOnly = true,
        order = 2000,
        name = "text"
    )
    private FormattedCharSequence rfu$styleChatLine(
        FormattedCharSequence text,
        @Share("rfu$isChatLine") LocalBooleanRef isChatLine,
        @Share("rfu$isChatBodyLine") LocalBooleanRef isChatBodyLine
    ) {
        if (text == null || !isChatLine.get()) return text;
        return ChatCosmetics.styleLine(text, isChatBodyLine.get());
    }
}
