package cloud.glitchdev.rfu.mixin;

import cloud.glitchdev.rfu.events.managers.inventory.SlotClickedEvents;
import cloud.glitchdev.rfu.events.managers.render.SlotRenderEvents;
import cloud.glitchdev.rfu.gui.window.HudWindow;
import net.minecraft.client.gui.GuiGraphicsExtractor;
//? if >=26.4 {
import net.minecraft.client.gui.components.inventory.SlotWidget;
import com.llamalad7.mixinextras.sugar.Local;
import org.spongepowered.asm.mixin.Shadow;
//?}
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractContainerScreen.class)
public class AbstractContainerScreenMixin {
    //? if >=26.4 {
    @Shadow protected int leftPos;
    @Shadow protected int topPos;

    @Inject(method = "extractSlots", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/inventory/AbstractContainerScreen;updateQuickCrafting(Lnet/minecraft/client/gui/components/inventory/SlotWidget;)V"))
    private void rfu$onSlotRender(GuiGraphicsExtractor graphics, CallbackInfo ci, @Local(name = "slotWidget") SlotWidget slotWidget) {
        graphics.pose().pushMatrix();
        graphics.pose().translate(leftPos, topPos);
        SlotRenderEvents.INSTANCE.getRunTasks().invoke(graphics, (AbstractContainerScreen<?>) (Object) this, slotWidget.slot());
        graphics.pose().popMatrix();
    }
    //?} else {
    /*@Inject(method = "extractSlot", at = @At("HEAD"))
    private void rfu$onSlotRender(GuiGraphicsExtractor graphics, Slot slot, int mouseX, int mouseY, CallbackInfo ci) {
        SlotRenderEvents.INSTANCE.getRunTasks().invoke(graphics, (AbstractContainerScreen<?>) (Object) this, slot);
    }
    *///?}

    @Inject(method = "init", at = @At("TAIL"))
    private void rfu$onInit(CallbackInfo ci) {
        HudWindow.INSTANCE.onInventoryOpened((AbstractContainerScreen<?>) (Object) this);
    }

    @Inject(method = "removed", at = @At("TAIL"))
    private void rfu$onRemoved(CallbackInfo ci) {
        HudWindow.INSTANCE.onInventoryClosed();
    }

    //? if >=26.4 {
    @Inject(method = "slotClicked", at = @At("HEAD"))
    private void onSlotClicked(SlotWidget slotWidget, int slotId, int buttonNum, ContainerInput containerInput, CallbackInfo ci) {
        Slot slot = slotWidget == null ? null : slotWidget.slot();
    //?} else {
    /*@Inject(method = "slotClicked(Lnet/minecraft/world/inventory/Slot;IILnet/minecraft/world/inventory/ContainerInput;)V", at = @At("HEAD"))
    private void onSlotClicked(Slot slot, int slotId, int buttonNum, ContainerInput containerInput, CallbackInfo ci) {
    *///?}
        if (slot != null && slotId >= 0) {
            SlotClickedEvents.INSTANCE.getRunTasks().invoke(slot, ((AbstractContainerScreen<?>) (Object) this));
        }
    }
}
