package cloud.glitchdev.rfu.mixin;

import cloud.glitchdev.rfu.feature.cosmetics.CosmeticsManager;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix3x2f;
import org.jspecify.annotations.NonNull;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.function.Consumer;

@Mixin(ChatComponent.class)
public abstract class ChatComponentMixin {
    @WrapOperation(
        //? if >=26.4 {
        method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/gui/Font;ILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;Z)V",
        //?} else {
        /*method = "extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/gui/Font;IIILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;Z)V",
        *///?}
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/ChatComponent;extractRenderState(Lnet/minecraft/client/gui/components/ChatComponent$ChatGraphicsAccess;IILnet/minecraft/client/gui/components/ChatComponent$DisplayMode;)V"
        )
    )
    private void rfu$wrapChatGraphicsAccess(
        ChatComponent instance,
        ChatComponent.ChatGraphicsAccess graphics,
        int screenHeight,
        int ticks,
        ChatComponent.DisplayMode displayMode,
        Operation<Void> original
    ) {
        ChatComponent.ChatGraphicsAccess wrapped = new ChatComponent.ChatGraphicsAccess() {
            @Override
            public void updatePose(@NonNull Consumer<Matrix3x2f> consumer) {
                graphics.updatePose(consumer);
            }

            @Override
            public void fill(int x0, int y0, int x1, int y1, int color) {
                graphics.fill(x0, y0, x1, y1, color);
            }

            @Override
            public boolean handleMessage(int y, float alpha, @NonNull FormattedCharSequence text) {
                CosmeticsManager.trackChatLine(text);
                return graphics.handleMessage(y, alpha, text);
            }

            @Override
            public void handleTag(int x0, int y0, int x1, int y1, float alpha, @NonNull GuiMessageTag tag) {
                graphics.handleTag(x0, y0, x1, y1, alpha, tag);
            }

            @Override
            public void handleTagIcon(int x, int y, boolean hovered, @NonNull GuiMessageTag tag, GuiMessageTag.@NonNull Icon icon) {
                graphics.handleTagIcon(x, y, hovered, tag, icon);
            }
        };
        original.call(instance, wrapped, screenHeight, ticks, displayMode);
    }
}