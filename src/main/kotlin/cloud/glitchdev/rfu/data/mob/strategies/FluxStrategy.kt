package cloud.glitchdev.rfu.data.mob.strategies

import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.constants.text.TextColor
import cloud.glitchdev.rfu.data.mob.DeployableManager.Deployable
import cloud.glitchdev.rfu.data.mob.DeployableType
import cloud.glitchdev.rfu.utils.dsl.toUnformattedString
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.decoration.ArmorStand

class FluxStrategy : DeployableStrategy {
    override val type = DeployableType.FLUX

    private val fluxRegex = """(?i)(Mana\s?Flux|Overflux|Plasmaflux) (\d+)s""".toRegex()

    private data class FluxInfo(
        val name: String,
        val accentLabel: String,
        val range: Double,
        val labelColor: TextColor,
    )

    private val candidates = mutableListOf<Deployable>()

    private fun getFluxInfo(matchedName: String): FluxInfo? {
        val lower = matchedName.lowercase()
        return when {
            lower.contains("plasmaflux") -> FluxInfo("Plasmaflux", "+125%", 20.0, TextColor.MAGENTA)
            lower.contains("overflux") -> FluxInfo("Overflux", "+100%", 18.0, TextColor.LIGHT_RED)
            lower.contains("mana flux") || lower.contains("manaflux") -> FluxInfo("Mana Flux", "+50%", 18.0, TextColor.AQUAMARINE)
            else -> null
        }
    }

    override fun resetSession() {
        candidates.clear()
    }

    override fun startTick() {
        candidates.clear()
    }

    override fun processEntity(entity: Entity) {
        if (entity !is ArmorStand) return
        if (!entity.hasCustomName()) return
        val name = entity.name.toUnformattedString()
        val result = fluxRegex.find(name) ?: return
        val matchedName = result.groupValues.getOrNull(1) ?: return
        val seconds = result.groupValues.getOrNull(2)?.toIntOrNull() ?: return
        val info = getFluxInfo(matchedName) ?: return

        candidates.add(
            Deployable(
                type = DeployableType.FLUX,
                endTimeMillis = System.currentTimeMillis() + seconds * 1_000L,
                accentLabel = info.accentLabel,
                posX = entity.x,
                posZ = entity.z,
                highestY = entity.y,
                customName = info.name,
                labelColorOverride = info.labelColor,
                rangeOverride = info.range,
                displayedSeconds = seconds,
            )
        )
    }

    override fun getResult(): Deployable? {
        if (candidates.isEmpty()) return null
        val playerPos = mc.player?.position()
        val inRange = if (playerPos != null) {
            candidates.filter { it.isInRange(playerPos) }
        } else {
            candidates
        }
        val pool = inRange.ifEmpty { candidates }
        return pool.maxByOrNull { it.displayedSeconds ?: 0 }
    }
}
