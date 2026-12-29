package cloud.glitchdev.rfu.data.fishing

import cloud.glitchdev.rfu.constants.fishing.FishingIslands
import cloud.glitchdev.rfu.constants.fishing.LiquidTypes
import cloud.glitchdev.rfu.utils.JsonFile
import net.minecraft.core.BlockPos

object HotspotCache {
    private val storage = JsonFile(
        filename = "hotspots.json",
        type = CacheStorage::class.java,
        defaultFactory = { CacheStorage() },
        onReload = { rebuildIslandIndex() }
    )

    private val cache: MutableMap<String, HotspotData>
        get() = storage.data.hotspots

    @Volatile
    private var islandIndex: Map<FishingIslands?, List<Pair<BlockPos, HotspotData>>>? = null

    private fun getKey(pos: BlockPos, island: FishingIslands?): String {
        return "${island?.island}_${pos.x},${pos.y},${pos.z}"
    }

    private fun rebuildIslandIndex() {
        synchronized(cache) {
            islandIndex = null
        }
    }

    private fun getOrCreate(pos: BlockPos, liquid: LiquidTypes, island: FishingIslands?): HotspotData {
        val key = getKey(pos, island)
        return synchronized(cache) {
            val existing = cache[key]
            if (existing != null) {
                if (existing.island != island) {
                    existing.island = island
                    islandIndex = null
                }
                existing.liquid = liquid
                existing
            } else {
                val created = HotspotData(liquid, island)
                cache[key] = created
                islandIndex = null
                created
            }
        }
    }

    fun addMeasurement(pos: BlockPos, distance: Double, liquid: LiquidTypes, island: FishingIslands?) {
        val data = getOrCreate(pos, liquid, island)
        data.recordMeasurement(distance)
    }

    fun updateBuff(pos: BlockPos, liquid: LiquidTypes, buff: String, island: FishingIslands?) {
        val data = getOrCreate(pos, liquid, island)
        data.setSessionBuff(buff)
        data.lastMetadataUpdate = System.currentTimeMillis()
    }

    fun getMedian(pos: BlockPos, island: FishingIslands?): Float? {
        val key = getKey(pos, island)
        val data = synchronized(cache) { cache[key] } ?: return null
        return data.computeMedianAmortized()
    }

    fun getRadius(pos: BlockPos, island: FishingIslands?): Float? {
        val key = getKey(pos, island)
        return synchronized(cache) {
            cache[key]?.radius
        }
    }

    fun updateRadius(pos: BlockPos, radius: Float, island: FishingIslands?) {
        val key = getKey(pos, island)
        synchronized(cache) {
            val data = cache[key] ?: return@synchronized
            data.radius = radius
        }
    }

    fun getCachedEntries(island: FishingIslands?): List<Pair<BlockPos, HotspotData>> {
        val current = islandIndex
        if (current != null) {
            return current[island].orEmpty()
        }
        val built = synchronized(cache) {
            val existing = islandIndex
            if (existing != null) return@synchronized existing
            val grouped = HashMap<FishingIslands?, MutableList<Pair<BlockPos, HotspotData>>>()
            for ((key, data) in cache) {
                val coordsPart = key.substringAfterLast('_')
                val coords = coordsPart.split(",")
                if (coords.size != 3) continue
                val x = coords[0].toIntOrNull() ?: continue
                val y = coords[1].toIntOrNull() ?: continue
                val z = coords[2].toIntOrNull() ?: continue
                val pos = BlockPos(x, y, z)
                grouped.getOrPut(data.island) { ArrayList() }.add(pos to data)
            }
            islandIndex = grouped
            grouped
        }
        return built[island].orEmpty()
    }

    fun clearSessionBuffs() {
        synchronized(cache) {
            cache.values.forEach { it.clearSession() }
        }
    }
}
