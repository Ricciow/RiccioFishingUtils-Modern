package cloud.glitchdev.rfu.constants.fishing

import cloud.glitchdev.rfu.model.data.DataOption
import com.google.gson.annotations.SerializedName
//? if >=26.4 {
import net.minecraft.world.level.material.FluidIds
//?} else {
/*import net.minecraft.tags.FluidTags
*///?}

enum class LiquidTypes(val liquid : String) {
    @SerializedName("Lava")
    LAVA("Lava"),
    @SerializedName("Water")
    WATER("Water");

    //~ if >=26.4 'FluidTags' -> 'FluidIds' {
    val fluidKey get() = if (isLava()) FluidIds.LAVA else FluidIds.WATER
    //~}

    fun isLava() : Boolean = this == LAVA
    fun isWater() : Boolean = this == WATER

    fun toDataOption() : DataOption {
        return DataOption(this, this.liquid)
    }

    companion object {
        fun toDataOptions() : ArrayList<DataOption> {
            return LiquidTypes.entries.map { liquid ->
                liquid.toDataOption()
            } as ArrayList<DataOption>
        }
    }
}