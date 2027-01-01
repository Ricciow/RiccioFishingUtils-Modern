package cloud.glitchdev.rfu.mixin;

import cloud.glitchdev.rfu.events.managers.entity.EntityAddedEvents;
import cloud.glitchdev.rfu.events.managers.entity.EntityDataEvents;
import cloud.glitchdev.rfu.events.managers.entity.EntityRemovedEvents;
import cloud.glitchdev.rfu.events.managers.entity.EntityStatusEvents;
import cloud.glitchdev.rfu.events.managers.entity.ItemPickupEvents;
import cloud.glitchdev.rfu.events.managers.inventory.ContainerEvents;
import cloud.glitchdev.rfu.events.managers.inventory.SetSlotEvents;
import cloud.glitchdev.rfu.events.managers.lifecycle.SetTimeEvents;
import cloud.glitchdev.rfu.events.managers.render.ParticleRenderEvents;
import cloud.glitchdev.rfu.events.wrappers.VoidCancelable;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public class ClientPacketListenerMixin {
    @Shadow private ClientLevel level;

    @Inject(method = "handleAddEntity", at = @At("TAIL"))
    private void onEntityAdded(ClientboundAddEntityPacket packet, CallbackInfo ci) {
        if (!EntityAddedEvents.INSTANCE.hasTasks()) return;
        Entity entity = this.level.getEntity(packet.getId());
        if (entity != null) {
            EntityAddedEvents.INSTANCE.getRunTasks().invoke(entity);
        }
    }

    @Inject(method = "handleSetEntityData", at = @At("TAIL"))
    private void onEntityData(ClientboundSetEntityDataPacket packet, CallbackInfo ci) {
        if (!EntityDataEvents.INSTANCE.hasTasks()) return;
        Entity entity = this.level.getEntity(packet.id());
        if (entity != null) {
            EntityDataEvents.INSTANCE.getRunTasks().invoke(entity);
        }
    }

    @Inject(method = "handleContainerContent", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
        target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V"))
    private void onContainerContentPacket(ClientboundContainerSetContentPacket packet, CallbackInfo ci) {
        if (!ContainerEvents.INSTANCE.hasTasks()) return;
        ContainerEvents.INSTANCE.getRunTasks().invoke(packet.containerId(), packet.items());
    }

    @Inject(method = "handleRemoveEntities", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
        target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V"))
    private void onEntitiesRemoved(ClientboundRemoveEntitiesPacket packet, CallbackInfo ci) {
        if (!EntityRemovedEvents.INSTANCE.hasTasks()) return;
        //~ if >=26.3 'getEntityIds' -> 'entityIds' {
        for (int entityId : packet.entityIds()) {
        //~}
            EntityRemovedEvents.INSTANCE.getRunTasks().invoke(entityId);
        }
    }

    @Inject(method = "handleContainerSetSlot", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
        target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V"))
    private void handleContainerSetSlot(ClientboundContainerSetSlotPacket packet, CallbackInfo ci) {
        if (!SetSlotEvents.INSTANCE.hasTasks()) return;
        SetSlotEvents.INSTANCE.getRunTasks().invoke(packet.getContainerId(), packet.getSlot(), packet.getItem());
    }

    @Inject(method = "handleSetPlayerInventory", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
        target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V"))
    private void handleSetPlayerInventory(ClientboundSetPlayerInventoryPacket packet, CallbackInfo ci) {
        if (!SetSlotEvents.INSTANCE.hasTasks()) return;
        SetSlotEvents.INSTANCE.getRunTasks().invoke(-2, packet.slot(), packet.contents());
    }

    @Inject(method = "handleParticleEvent", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
        target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V"), cancellable = true)
    private void handleLevelParticles(ClientboundLevelParticlesPacket packet, CallbackInfo ci) {
        if (!ParticleRenderEvents.INSTANCE.hasTasks()) return;
        VoidCancelable cancelable = new VoidCancelable(ci);
        ParticleRenderEvents.INSTANCE.getRunTasks().invoke(packet, cancelable);
    }

    @Inject(method = "handleEntityEvent", at = @At("TAIL"))
    private void onEntityEvent(ClientboundEntityEventPacket packet, CallbackInfo ci) {
        if (!EntityStatusEvents.INSTANCE.hasTasks()) return;
        Entity entity = packet.getEntity(this.level);
        if (entity != null) {
            EntityStatusEvents.INSTANCE.getRunTasks().invoke(entity, packet.getEventId());
        }
    }

    @Inject(method = "handleTakeItemEntity", at = @At(value = "INVOKE", shift = At.Shift.AFTER,
        target = "Lnet/minecraft/network/protocol/PacketUtils;ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketListener;Lnet/minecraft/network/PacketProcessor;)V"))
    private void onItemPickup(ClientboundTakeItemEntityPacket packet, CallbackInfo ci) {
        if (!ItemPickupEvents.INSTANCE.hasTasks()) return;
        //? if >=26.4 {
        Entity entity = this.level.getEntity(packet.itemId());
        int collectorId = packet.playerId();
        int amount = packet.amount();
        //?} else {
        /*Entity entity = this.level.getEntity(packet.getItemId());
        int collectorId = packet.getPlayerId();
        int amount = packet.getAmount();
        *///?}
        if (entity instanceof ItemEntity item) {
            ItemPickupEvents.INSTANCE.getRunTasks().invoke(collectorId, item, amount);
        }
    }

    // Run after vanilla's thread check so each packet fires once on the client thread.
    @Inject(method = "handleSetTime", at = @At("TAIL"))
    private void onSetTime(ClientboundSetTimePacket packet, CallbackInfo ci) {
        if (!SetTimeEvents.INSTANCE.hasTasks()) return;
        SetTimeEvents.INSTANCE.getRunTasks().invoke(packet.gameTime());
    }
}
