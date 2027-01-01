package cloud.glitchdev.rfu.data.fishing

import cloud.glitchdev.rfu.constants.fishing.FishingIslands
import cloud.glitchdev.rfu.constants.fishing.HotSpotConstants
import cloud.glitchdev.rfu.constants.fishing.LiquidTypes
import java.util.Arrays

data class HotspotData(
    var liquid: LiquidTypes,
    var island: FishingIslands?,
    var radius: Float = 0f
) {
    @Transient
    private var _sessionBuff: String? = ""
    val sessionBuff: String
        get() {
            if (_sessionBuff == null) _sessionBuff = ""
            return _sessionBuff!!
        }

    fun setSessionBuff(buff: String) {
        _sessionBuff = buff
    }

    fun clearSession() {
        _sessionBuff = ""
        _lastMetadataUpdate = 0L
        synchronized(getMeasurementLock()) {
            measurementCount = 0
            measurementHead = 0
            samplesSinceMedian = 0
            lastMedianComputeMs = 0L
            cachedMedian = 0f
            hasCachedMedian = false
        }
    }

    @Transient
    private var _lastMetadataUpdate: Long? = 0L
    var lastMetadataUpdate: Long
        get() {
            if (_lastMetadataUpdate == null) _lastMetadataUpdate = 0L
            return _lastMetadataUpdate!!
        }
        set(value) {
            _lastMetadataUpdate = value
        }

    @Transient
    private var _measurementLock: Any? = null
    @Transient
    private var measurementRing: DoubleArray? = null
    @Transient
    private var measurementCount: Int = 0
    @Transient
    private var measurementHead: Int = 0
    @Transient
    private var samplesSinceMedian: Int = 0
    @Transient
    private var lastMedianComputeMs: Long = 0L
    @Transient
    private var cachedMedian: Float = 0f
    @Transient
    private var hasCachedMedian: Boolean = false

    private fun getMeasurementLock(): Any {
        var lock = _measurementLock
        if (lock == null) {
            lock = Any()
            _measurementLock = lock
        }
        return lock
    }

    internal fun recordMeasurement(distance: Double) {
        synchronized(getMeasurementLock()) {
            val capacity = HotSpotConstants.MAX_SESSION_MEASUREMENTS
            val ring = measurementRing ?: DoubleArray(capacity).also { measurementRing = it }
            if (measurementCount == 0 && radius > 0f) {
                val pad = HotSpotConstants.INITIAL_MEASUREMENT_PADDING.coerceAtMost(capacity)
                val padVal = radius.toDouble()
                for (i in 0 until pad) {
                    ring[i] = padVal
                }
                measurementCount = pad
                measurementHead = pad % capacity
            }

            ring[measurementHead] = distance
            measurementHead = (measurementHead + 1) % capacity
            if (measurementCount < capacity) {
                measurementCount++
            }
            samplesSinceMedian++
        }
    }

    internal fun computeMedianAmortized(nowMs: Long = System.currentTimeMillis()): Float {
        synchronized(getMeasurementLock()) {
            val count = measurementCount
            if (count == 0) return radius

            val shouldRecompute = !hasCachedMedian ||
                cachedMedian == 0f ||
                samplesSinceMedian >= MEDIAN_RECOMPUTE_SAMPLES ||
                (samplesSinceMedian > 0 && nowMs - lastMedianComputeMs >= MEDIAN_RECOMPUTE_INTERVAL_MS)

            if (!shouldRecompute) return cachedMedian

            val ring = measurementRing ?: return radius
            val sorted = ring.copyOf(count)
            Arrays.sort(sorted)
            val median = sorted[count / 2].toFloat()
            cachedMedian = median
            hasCachedMedian = true
            samplesSinceMedian = 0
            lastMedianComputeMs = nowMs
            return median
        }
    }

    companion object {
        private const val MEDIAN_RECOMPUTE_SAMPLES = 8
        private const val MEDIAN_RECOMPUTE_INTERVAL_MS = 250L
    }
}

data class CacheStorage(
    val hotspots: MutableMap<String, HotspotData> = LinkedHashMap()
)
