package cloud.glitchdev.rfu.feature.fishing

import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.config.categories.GeneralFishing
import cloud.glitchdev.rfu.data.ArmorSet
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.inventory.ArmorChangeEventManager
import cloud.glitchdev.rfu.events.managers.inventory.registerArmorChangeEvent
import cloud.glitchdev.rfu.events.managers.lifecycle.registerTickEvent
import cloud.glitchdev.rfu.feature.Feature
import cloud.glitchdev.rfu.feature.RFUFeature
import cloud.glitchdev.rfu.gui.hud.elements.BobbinTimeDisplay
import cloud.glitchdev.rfu.utils.World
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.world.entity.player.Player
import net.minecraft.world.entity.projectile.FishingHook
import net.minecraft.world.phys.Vec3
import kotlin.math.abs

@RFUFeature
object BobbinTime : Feature {
    var bobberCount = 0
        private set
    var totalRatePerBobber = 0.0
        private set
    var hasBobbinTimeArmor = false
        private set
    val buffPercentage: Double
        get() = calculateBuffPercentage(bobberCount, totalRatePerBobber)

    override fun onInitialize(scope: EventScope) {
        scope.registerArmorChangeEvent {
            updateState()
        }
        scope.registerTickEvent(interval = 20) {
            updateState()
        }
        updateState()
    }

    fun updateState() {
        val player = mc.player
        val world = mc.level

        val newRate: Double
        val newHasArmor: Boolean
        val newCount: Int

        if (player == null || world == null || !World.isInSkyblock) {
            newRate = 0.0
            newHasArmor = false
            newCount = 0
        } else {
            val armor = ArmorChangeEventManager.currentArmorSet
            newRate = armor.bobbinTimeRate
            newHasArmor = armor.hasBobbinTimeArmor
            newCount = if (newHasArmor && GeneralFishing.bobbinTimeDisplay) {
                countNearbyBobbers(world, player.position())
            } else {
                0
            }
        }

        if (newCount != bobberCount || newRate != totalRatePerBobber || newHasArmor != hasBobbinTimeArmor) {
            bobberCount = newCount
            totalRatePerBobber = newRate
            hasBobbinTimeArmor = newHasArmor
            BobbinTimeDisplay.updateState()
        }
    }

    fun calculateCurrentBuffPercentage(player: Player): Double? {
        val world = mc.level ?: return null
        val armor = if (player === mc.player) ArmorChangeEventManager.currentArmorSet else ArmorSet.fromPlayer(player)
        if (!armor.hasBobbinTimeArmor) return null

        return calculateBuffPercentage(countNearbyBobbers(world, player.position()), armor.bobbinTimeRate)
    }

    private fun calculateBuffPercentage(bobbers: Int, ratePerBobber: Double): Double =
        bobbers.coerceAtMost(5) * ratePerBobber

    private fun countNearbyBobbers(world: ClientLevel, playerPos: Vec3): Int {
        var count = 0
        for (entity in world.entitiesForRendering()) {
            if (entity !is FishingHook) continue
            val dx = abs(entity.x - playerPos.x)
            val dy = abs(entity.y - playerPos.y)
            val dz = abs(entity.z - playerPos.z)
            if (dx <= 30.4 && dy <= 30.4 && dz <= 30.4) {
                count++
            }
        }
        return count
    }
}
