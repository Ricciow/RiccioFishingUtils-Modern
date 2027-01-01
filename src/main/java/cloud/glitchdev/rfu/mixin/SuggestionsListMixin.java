package cloud.glitchdev.rfu.mixin;

import cloud.glitchdev.rfu.config.categories.OtherSettings;
import cloud.glitchdev.rfu.feature.other.EmojiSuggestion;
import com.mojang.brigadier.suggestion.Suggestion;
import net.minecraft.client.gui.components.CommandSuggestions;
import net.minecraft.client.input.KeyEvent;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import com.mojang.brigadier.suggestion.Suggestions;
import java.util.List;

@Mixin(targets = "net.minecraft.client.gui.components.CommandSuggestions$SuggestionsList")
public abstract class SuggestionsListMixin {
    @Shadow @Final
    CommandSuggestions this$0;
    @Shadow @Final
    private List<Suggestion> suggestionList;
    @Shadow private int current;
    @Shadow public abstract void useSuggestion();

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void rfu$onKeyPressed(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (event.isConfirmation() && OtherSettings.INSTANCE.getReturnCompletesEmoji()) {
            if (this.current >= 0 && this.current < this.suggestionList.size()) {
                Suggestion suggestion = this.suggestionList.get(this.current);
                if (suggestion instanceof EmojiSuggestion) {
                    this.useSuggestion();
                    this.rfu$closeSuggestions();
                    cir.setReturnValue(true);
                }
            }
        }
    }

    @WrapOperation(
        method = "mouseClicked",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/components/CommandSuggestions$SuggestionsList;useSuggestion()V")
    )
    private void rfu$closeOnEmojiClick(CommandSuggestions.SuggestionsList instance, Operation<Void> original) {
        Suggestion selected = this.current >= 0 && this.current < this.suggestionList.size()
            ? this.suggestionList.get(this.current)
            : null;
        original.call(instance);
        if (selected instanceof EmojiSuggestion) {
            this.rfu$closeSuggestions();
        }
    }

    @WrapOperation(
        method = "extractRenderState",
        at = @At(value = "INVOKE", target = "Lcom/mojang/brigadier/suggestion/Suggestion;getText()Ljava/lang/String;")
    )
    private String rfu$redirectGetTextInExtractRenderState(Suggestion suggestion, Operation<String> original) {
        if (suggestion instanceof EmojiSuggestion emojiSuggestion) {
            return emojiSuggestion.getDisplayText();
        }
        return original.call(suggestion);
    }

    private void rfu$closeSuggestions() {
        this$0.hide();
        CommandSuggestionsAccessor accessor = (CommandSuggestionsAccessor) this$0;
        accessor.rfu$getInput().setSuggestion(null);
        accessor.rfu$setPendingSuggestions(Suggestions.empty());
    }
}