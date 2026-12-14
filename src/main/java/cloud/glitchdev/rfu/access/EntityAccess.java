package cloud.glitchdev.rfu.access;

//? if >=26.4 {
import net.minecraft.world.entity.EntityFluidInteraction;
//?}
import java.awt.Color;

public interface EntityAccess {
    //? if >=26.4 {
    EntityFluidInteraction rfu$getFluidInteraction();
    //?}
    void rfu$setGlowing(boolean glowing);
    boolean rfu$isGlowing();
    void rfu$setGlowColor(Color color);
    Color rfu$getGlowColor();
}
