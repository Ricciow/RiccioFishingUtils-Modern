package cloud.glitchdev.rfu.data.other

import cloud.glitchdev.rfu.constants.text.EmojiData
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.feature.Feature
import cloud.glitchdev.rfu.feature.RFUFeature
import cloud.glitchdev.rfu.utils.JsonFile
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.exp
import kotlin.math.ln

@RFUFeature
object EmojiPreferences : Feature {
    private const val MILLIS_PER_DAY = 86_400_000.0
    private const val FRECENCY_DECAY_DAYS = 14.0
    private const val MAX_TRACKED_USAGE = 200
    private const val PRUNED_TRACKED_USAGE = 150

    @Volatile
    private var file: JsonFile<Data>? = null
    private val version = AtomicLong(0L)
    private val usageLock = Any()

    val disabledVersion: Long
        get() = version.get()

    override fun onInitialize(scope: EventScope) {
        if (file == null) {
            file = JsonFile(filename = "emoji_preferences.json", type = Data::class.java, defaultFactory = ::Data)
            version.incrementAndGet()
        }
    }

    fun isEnabled(emoji: EmojiData): Boolean {
        val disabled = file?.data?.disabled ?: return true
        return disabled.isEmpty() || !disabled.contains(emoji.primaryAlias)
    }

    fun setEnabled(emoji: EmojiData, enabled: Boolean) {
        val preferences = checkNotNull(file)
        val disabled = preferences.data.disabled
        val updated = if (enabled) disabled - emoji.primaryAlias else disabled + emoji.primaryAlias
        if (updated == disabled) return
        preferences.data.disabled = updated
        version.incrementAndGet()
        preferences.save()
    }

    fun isMessageReplacementEnabled(emoji: EmojiData): Boolean {
        val disabled = file?.data?.disabledMessageReplacements ?: return true
        return disabled.isEmpty() || !disabled.contains(emoji.id)
    }

    fun setMessageReplacementEnabled(emoji: EmojiData, enabled: Boolean) {
        val preferences = checkNotNull(file)
        val disabled = preferences.data.disabledMessageReplacements
        val updated = if (enabled) disabled - emoji.id else disabled + emoji.id
        if (updated == disabled) return
        preferences.data.disabledMessageReplacements = updated
        preferences.save()
    }

    fun recordUsage(emoji: EmojiData, nowMillis: Long = System.currentTimeMillis()) {
        recordUsage(listOf(emoji), nowMillis)
    }

    fun recordUsage(emojis: Collection<EmojiData>, nowMillis: Long = System.currentTimeMillis()) {
        val preferences = file ?: return
        if (emojis.isEmpty()) return

        val keys = emojis.mapTo(LinkedHashSet()) { usageKey(it) }
        synchronized(usageLock) {
            val current = preferences.data.usage.orEmpty()
            val updated = LinkedHashMap(current)
            for (key in keys) {
                val previous = updated[key]
                updated[key] = UsageStats(
                    count = (previous?.count ?: 0) + 1,
                    lastUsed = maxOf(previous?.lastUsed ?: 0L, nowMillis),
                )
            }
            preferences.data.usage = if (updated.size > MAX_TRACKED_USAGE) {
                updated.entries
                    .sortedByDescending { (_, stats) -> computeFrecency(stats, nowMillis) }
                    .take(PRUNED_TRACKED_USAGE)
                    .associateTo(LinkedHashMap(PRUNED_TRACKED_USAGE)) { it.key to it.value }
            } else {
                updated
            }
        }
        preferences.save()
    }

    fun frecencyScore(emoji: EmojiData, nowMillis: Long = System.currentTimeMillis()): Double {
        val stats = file?.data?.usage?.get(usageKey(emoji)) ?: return 0.0
        return computeFrecency(stats, nowMillis)
    }

    private fun computeFrecency(stats: UsageStats, nowMillis: Long): Double {
        if (stats.count <= 0) return 0.0
        val ageDays = (nowMillis - stats.lastUsed).coerceAtLeast(0L).toDouble() / MILLIS_PER_DAY
        val decay = 0.25 + 1.75 * exp(-ageDays / FRECENCY_DECAY_DAYS)
        return ln(1.0 + stats.count.toDouble()) * decay
    }

    private fun usageKey(emoji: EmojiData): String =
        emoji.id.ifBlank { emoji.primaryAlias }.lowercase()

    data class UsageStats(
        val count: Int = 0,
        val lastUsed: Long = 0L,
    )

    private class Data {
        @Volatile
        var disabled: Set<String> = emptySet()
        @Volatile
        var disabledMessageReplacements: Set<String> = emptySet()
        @Volatile
        var usage: Map<String, UsageStats>? = emptyMap()
    }
}
