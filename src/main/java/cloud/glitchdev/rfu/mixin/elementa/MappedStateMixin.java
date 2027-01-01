package cloud.glitchdev.rfu.mixin.elementa;

import cloud.glitchdev.rfu.config.categories.OtherSettings;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import gg.essential.elementa.state.BasicState;
import gg.essential.elementa.state.MappedState;
import gg.essential.elementa.state.State;
import kotlin.Unit;
import kotlin.jvm.functions.Function0;
import kotlin.jvm.functions.Function1;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import java.lang.ref.WeakReference;
import java.util.concurrent.atomic.AtomicReference;

@Mixin(value = MappedState.class, remap = false)
public abstract class MappedStateMixin<T, U> extends BasicState<U> {
    @Shadow @Final private Function1<T, U> mapper;

    public MappedStateMixin(U valueBacker) {
        super(valueBacker);
    }

    @WrapOperation(
        method = {"<init>", "rebind"},
        at = @At(value = "INVOKE", target = "Lgg/essential/elementa/state/State;onSetValue(Lkotlin/jvm/functions/Function1;)Lkotlin/jvm/functions/Function0;")
    )
    private Function0<Unit> rfu$wrapOnSetValue(State<T> state, Function1<T, Unit> listener, Operation<Function0<Unit>> original) {
        if (!OtherSettings.INSTANCE.getPatchElementaMemoryLeaks()) {
            return original.call(state, listener);
        }

        WeakReference<MappedStateMixin<T, U>> weakRef = new WeakReference<>(this);
        AtomicReference<Function0<Unit>> unregisterRef = new AtomicReference<>();

        Function1<T, Unit> weakListener = value -> {
            MappedStateMixin<T, U> mappedState = weakRef.get();
            if (mappedState != null) {
                mappedState.set(mappedState.mapper.invoke(value));
            } else {
                Function0<Unit> unregister = unregisterRef.getAndSet(null);
                if (unregister != null) {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc != null) {
                        mc.schedule(unregister::invoke);
                    }
                }
            }
            return Unit.INSTANCE;
        };

        Function0<Unit> unregister = original.call(state, weakListener);
        unregisterRef.set(unregister);
        return () -> {
            Function0<Unit> current = unregisterRef.getAndSet(null);
            if (current != null) {
                current.invoke();
            }
            return Unit.INSTANCE;
        };
    }
}
