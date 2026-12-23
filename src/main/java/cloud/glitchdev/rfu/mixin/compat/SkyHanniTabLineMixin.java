package cloud.glitchdev.rfu.mixin.compat;

import cloud.glitchdev.rfu.feature.cosmetics.CosmeticsManager;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;

/**
 * Renders RFU cosmetics inside SkyHanni's Compact Tab List.
 */
@Pseudo
@Mixin(targets = "at.hannibal2.skyhanni.features.misc.compacttablist.TabLine", remap = false)
public abstract class SkyHanniTabLineMixin {
    @Unique
    private static volatile @Nullable MethodHandle rfu$getComponentHandle;
    @Unique
    private static volatile @Nullable MethodHandle rfu$getTypeHandle;
    @Unique
    private static volatile boolean rfu$handlesReady = false;
    @Unique
    private static volatile boolean rfu$failed = false;

    @ModifyReturnValue(method = "getCustomName()Lnet/minecraft/network/chat/Component;", at = @At("RETURN"), order = 2000, require = 0)
    private @Nullable Component rfu$styleSkyHanniTabLine(@Nullable Component original) {
        if (rfu$failed || !rfu$isPlayerLine()) {
            return original;
        }
        try {
            Component base = original != null ? original : rfu$getComponent();
            Component styled = CosmeticsManager.styleTabComponentOrNull(base);
            return styled != null ? styled : original;
        } catch (Throwable ignored) {
            rfu$failed = true;
            return original;
        }
    }

    @SuppressWarnings("UnresolvedMixinReference")
    @WrapOperation(
        method = "getWidth()I",
        at = @At(
            value = "INVOKE",
            target = "Lnet/minecraft/client/gui/Font;width(Lnet/minecraft/network/chat/FormattedText;)I"
        ),
        require = 0
    )
    private int rfu$measureStyledSkyHanniTabLine(Font font, FormattedText text, Operation<Integer> original) {
        if (!rfu$failed && text instanceof Component component && rfu$isPlayerLine()) {
            try {
                Component styled = CosmeticsManager.styleTabComponentOrNull(component);
                if (styled != null) {
                    return original.call(font, styled);
                }
            } catch (Throwable ignored) {
                rfu$failed = true;
            }
        }
        return original.call(font, text);
    }

    @Unique
    private static void rfu$initHandles(Object self) {
        if (rfu$handlesReady) return;
        synchronized (SkyHanniTabLineMixin.class) {
            if (rfu$handlesReady) return;
            try {
                Class<?> cls = self.getClass();
                MethodHandles.Lookup lookup = MethodHandles.publicLookup();
                Method getComponentMethod = cls.getMethod("getComponent");
                Method getTypeMethod = cls.getMethod("getType");
                rfu$getComponentHandle = lookup.unreflect(getComponentMethod)
                    .asType(MethodType.methodType(Component.class, Object.class));
                rfu$getTypeHandle = lookup.unreflect(getTypeMethod)
                    .asType(MethodType.methodType(Enum.class, Object.class));
            } catch (Throwable ignored) {
                rfu$failed = true;
            } finally {
                rfu$handlesReady = true;
            }
        }
    }

    @Unique
    private boolean rfu$isPlayerLine() {
        if (rfu$failed) return false;
        if (!rfu$handlesReady) rfu$initHandles(this);
        MethodHandle handle = rfu$getTypeHandle;
        if (rfu$failed || handle == null) return false;
        try {
            Enum<?> type = (Enum<?>) handle.invokeExact((Object) this);
            return type != null && "PLAYER".equals(type.name());
        } catch (Throwable ignored) {
            rfu$failed = true;
            return false;
        }
    }

    @Unique
    private @Nullable Component rfu$getComponent() {
        if (rfu$failed) return null;
        if (!rfu$handlesReady) rfu$initHandles(this);
        MethodHandle handle = rfu$getComponentHandle;
        if (rfu$failed || handle == null) return null;
        try {
            return (Component) handle.invokeExact((Object) this);
        } catch (Throwable ignored) {
            rfu$failed = true;
            return null;
        }
    }
}