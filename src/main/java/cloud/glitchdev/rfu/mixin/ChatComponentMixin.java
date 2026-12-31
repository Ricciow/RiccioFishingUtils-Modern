package cloud.glitchdev.rfu.mixin;

import cloud.glitchdev.rfu.feature.cosmetics.ChatCosmetics;
import cloud.glitchdev.rfu.feature.other.EmojiFeature;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix3x2f;
import org.jspecify.annotations.NonNull;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;
import java.util.function.Consumer;

@Mixin(ChatComponent.class)
public abstract class ChatComponentMixin {
    @Shadow @Final private List<GuiMessage> allMessages;
    @Shadow private int chatScrollbarPos;
    @Shadow private boolean newMessageSinceScroll;
    @Shadow protected abstract void refreshTrimmedMessages();
    @Shadow public abstract void scrollChat(int posInc);

    @Unique
    private long rfu$lastChatLayoutKey = Long.MIN_VALUE;
    @Unique
    private boolean rfu$hasCosmeticWrappedLines = false;

    @Inject(method = "clearMessages", at = @At("HEAD"))
    private void rfu$onClearMessages(boolean clearSentMsgHistory, CallbackInfo ci) {
        this.rfu$hasCosmeticWrappedLines = false;
    }

    @Inject(method = "refreshTrimmedMessages", at = @At("HEAD"))
    private void rfu$onRefreshTrimmedMessages(CallbackInfo ci) {
        this.rfu$hasCosmeticWrappedLines = false;
    }

    @WrapOperation(
        method = "addMessageToDisplayQueue(Lnet/minecraft/client/multiplayer/chat/GuiMessage;)V",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/chat/GuiMessage;splitLines(Lnet/minecraft/client/gui/Font;I)Ljava/util/List;"
        )
    )
    private List<FormattedCharSequence> rfu$wrapCosmeticChatMessage(
        GuiMessage message,
        Font font,
        int maxWidth,
        Operation<List<FormattedCharSequence>> original
    ) {
        return EmojiFeature.withChatEmojiTagging(() -> {
            if (this.rfu$lastChatLayoutKey == Long.MIN_VALUE) {
                this.rfu$lastChatLayoutKey = ChatCosmetics.layoutKey();
            }
            if (ChatCosmetics.hasPotentialMatch(message)) {
                List<FormattedCharSequence> wrapped = ChatCosmetics.wrapMessageOrNull(message, font, maxWidth);
                if (wrapped != null) {
                    this.rfu$hasCosmeticWrappedLines = true;
                    return wrapped;
                }
                List<FormattedCharSequence> lines = original.call(message, font, maxWidth);
                ChatCosmetics.trackVanillaLines(lines);
                return lines;
            }
            return original.call(message, font, maxWidth);
        });
    }

    @Unique
    private void rfu$refreshChatLayoutIfNeeded() {
        long layoutKey = ChatCosmetics.layoutKey();
        if (layoutKey == this.rfu$lastChatLayoutKey) return;
        this.rfu$lastChatLayoutKey = layoutKey;
        if (!ChatCosmetics.shouldRefresh(this.allMessages, this.rfu$hasCosmeticWrappedLines)) return;

        int savedScroll = this.chatScrollbarPos;
        boolean savedNewMsg = this.newMessageSinceScroll;
        this.chatScrollbarPos = 0;
        this.refreshTrimmedMessages();
        this.newMessageSinceScroll = savedNewMsg;
        if (savedScroll > 0) {
            this.scrollChat(savedScroll);
        }
    }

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
        this.rfu$refreshChatLayoutIfNeeded();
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
                return graphics.handleMessage(y, alpha, ChatCosmetics.trackAndWrapLine(text));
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
