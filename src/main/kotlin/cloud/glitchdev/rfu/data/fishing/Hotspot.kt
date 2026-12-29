package cloud.glitchdev.rfu.data.fishing

import cloud.glitchdev.rfu.constants.fishing.FishingIslands
import cloud.glitchdev.rfu.constants.fishing.HotSpotConstants
import cloud.glitchdev.rfu.constants.fishing.HotspotType
import cloud.glitchdev.rfu.constants.fishing.LiquidTypes
import cloud.glitchdev.rfu.utils.World
import net.minecraft.core.BlockPos
import net.minecraft.world.phys.Vec3
import java.awt.Color
import java.util.UUID
import kotlin.math.abs

data class Hotspot(
    val uuid: UUID,
    val center: Vec3,
    var buff: String,
    var radius: Float = 0f,
    val liquid: LiquidTypes,
    val startTime: Long = System.currentTimeMillis(),
    val entityId: Int? = null
) {
    private var cachedBuff: String? = null
    private var cachedType: HotspotType = HotspotType.UNKNOWN

    val type: HotspotType
        get() {
            val currentBuff = buff
            if (cachedBuff != currentBuff) {
                cachedBuff = currentBuff
                cachedType = HotspotType.fromBuff(currentBuff)
            }
            return cachedType
        }
    val color: Color get() = type.color

    val blockPos = BlockPos.containing(center.x, center.y, center.z)
    var surfaceY: Double? = null
    var island: FishingIslands? = World.island
    var lastUpdate = System.currentTimeMillis()
    var isNotified = false
    var isExternal = false
    var virtualParticleCount = 0
    var rangeEntryTime: Long? = null

    private var pendingRadius: Float = 0f
    private var lastMedianChangeTime: Long = 0

    init {
        radius = HotspotCache.getRadius(blockPos, island) ?: 0f
        pendingRadius = radius
        lastMedianChangeTime = System.currentTimeMillis()
    }

    fun addParticleDistance(distance: Double) {
        HotspotCache.addMeasurement(blockPos, distance, liquid, island)
        val newMedian = HotspotCache.getMedian(blockPos, island) ?: 0f
        val now = System.currentTimeMillis()

        if (radius == 0f && newMedian > 0f) {
            radius = newMedian
            pendingRadius = newMedian
            lastMedianChangeTime = now
            HotspotCache.updateRadius(blockPos, radius, island)
        } else {
            if (abs(newMedian - pendingRadius) > HotSpotConstants.MEDIAN_STABILITY_TOLERANCE) {
                pendingRadius = newMedian
                lastMedianChangeTime = now
            } else if (now - lastMedianChangeTime >= HotSpotConstants.STABILITY_TIME_MS) {
                if (abs(radius - newMedian) > HotSpotConstants.MEDIAN_STABILITY_TOLERANCE) {
                    radius = newMedian
                    HotspotCache.updateRadius(blockPos, radius, island)
                }
            }
        }

        lastUpdate = now
    }
}
