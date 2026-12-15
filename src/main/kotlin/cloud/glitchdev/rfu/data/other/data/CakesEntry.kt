package cloud.glitchdev.rfu.data.other.data

import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

data class CakesEntry(
    val cakes: MutableList<Cake> = mutableListOf(),
    var lastCountedCycleAt: Instant? = null,
    var pendingCycleStart: Instant? = null,
    var pendingCycleLastEat: Instant? = null,
    var pendingCycleEaten: MutableSet<String>? = null
) : Entry {
    companion object {
        val CAKE_DURATION: Duration = 2.days
        val TABLIST_PRUNE_GAP: Duration = 10.minutes
        val CYCLE_SETTLE_TIME: Duration = 5.minutes
        val MIN_CYCLE_GAP: Duration = 20.hours
        const val MIN_CAKES_FOR_CYCLE: Int = 5
        const val MAX_MISSED_CYCLES: Int = 2
    }

    private fun getCake(name: String): Cake? {
        return cakes.find { it.name == name }
    }

    fun clearCakeList() {
        cakes.clear()
        lastCountedCycleAt = null
        pendingCycleStart = null
        pendingCycleLastEat = null
        pendingCycleEaten = null
    }

    fun getOutdatedCakes(now: Instant = Clock.System.now()): List<Cake> {
        return cakes.filter { it.isOutdated(now) }
    }

    fun expireAllCakes(now: Instant = Clock.System.now()): Boolean {
        val activeCakes = cakes.filterNot { it.isOutdated(now) }
        if (activeCakes.isEmpty()) return false

        val expiredDate = now - CAKE_DURATION - 1.seconds
        activeCakes.forEach { it.date = expiredDate }
        return true
    }

    fun refreshOutdatedCakes(remaining: Duration, now: Instant = Clock.System.now()): Boolean {
        if (remaining <= Duration.ZERO) return false
        val outdatedCakes = getOutdatedCakes(now)
        if (outdatedCakes.isEmpty()) return false

        val refreshedDate = now - CAKE_DURATION + remaining
        outdatedCakes.forEach { it.date = refreshedDate }
        return true
    }

    fun syncWithTablist(
        current: Int,
        total: Int,
        remaining: Duration,
        now: Instant = Clock.System.now()
    ): Boolean {
        if (total <= 0 || current != total) return false

        var changed = false

        if (cakes.size > total) {
            val sorted = cakes.sortedWith(
                compareByDescending<Cake> { it.effectiveLastEaten() }
                    .thenBy { it.isOutdated(now) }
            )
            val cutoff = sorted[total - 1].effectiveLastEaten()
            val activeCount = cakes.count { !it.isOutdated(now) }
            val toRemove = sorted.drop(total).filter { candidate ->
                (activeCount >= total && candidate.isOutdated(now)) ||
                    (cutoff - candidate.effectiveLastEaten() >= TABLIST_PRUNE_GAP)
            }.mapTo(hashSetOf()) { it.name }

            if (toRemove.isNotEmpty() && cakes.removeAll { it.name in toRemove }) {
                changed = true
            }
        }

        if (remaining > Duration.ZERO) {
            val activeCount = cakes.count { !it.isOutdated(now) }
            if (cakes.size <= total || activeCount < total) {
                if (refreshOutdatedCakes(remaining, now)) {
                    changed = true
                }
            }
        }

        return changed
    }

    fun eatCake(name: String, now: Instant = Clock.System.now()) {
        finalizePendingCycle(now)

        val cake = getCake(name)
        if (cake != null) {
            cake.date = now
            cake.lastEaten = now
            cake.missedCycles = 0
        } else {
            cakes.add(Cake(name = name, date = now, lastEaten = now))
        }

        if (pendingCycleStart == null) {
            pendingCycleStart = now
        }
        pendingCycleLastEat = now
        val eaten = pendingCycleEaten ?: mutableSetOf<String>().also { pendingCycleEaten = it }
        eaten.add(name)
    }

    fun finalizePendingCycle(now: Instant = Clock.System.now()): Boolean {
        val sessionStart = pendingCycleStart ?: return false
        val sessionEnd = pendingCycleLastEat ?: sessionStart
        if (now - sessionEnd < CYCLE_SETTLE_TIME) return false

        val eaten = pendingCycleEaten.orEmpty()
        pendingCycleStart = null
        pendingCycleLastEat = null
        pendingCycleEaten = null

        val lastCounted = lastCountedCycleAt
        val enoughCakes = eaten.size >= MIN_CAKES_FOR_CYCLE
        val enoughGap = lastCounted == null || (sessionStart - lastCounted) >= MIN_CYCLE_GAP
        if (enoughCakes && enoughGap) {
            lastCountedCycleAt = sessionStart
            for (cake in cakes) {
                if (cake.name !in eaten && cake.isOutdated(sessionEnd)) {
                    cake.missedCycles++
                }
            }
            cakes.removeAll { it.missedCycles >= MAX_MISSED_CYCLES }
        }

        return true
    }

    data class Cake(
        val name: String,
        var date: Instant,
        var lastEaten: Instant? = null,
        var missedCycles: Int = 0
    ) {
        fun effectiveLastEaten(): Instant = lastEaten ?: date

        fun isOutdated(now: Instant = Clock.System.now()): Boolean {
            return now - date > CAKE_DURATION
        }
    }
}
