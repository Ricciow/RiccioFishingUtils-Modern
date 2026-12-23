package cloud.glitchdev.rfu.utils

import cloud.glitchdev.rfu.config.categories.GeneralFishing
import cloud.glitchdev.rfu.config.categories.OtherSettings
import cloud.glitchdev.rfu.utils.dsl.toExactRegex
import it.unimi.dsi.fastutil.objects.Reference2ObjectLinkedOpenHashMap
import net.minecraft.ChatFormatting
import net.minecraft.core.component.DataComponents
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.ItemLore
import java.util.Locale

object ItemCountUtils {
    private const val MAX_CACHE_SIZE = 256
    private val REMAINING_COUNT_REGEX = """(Bait|Arrows) Remaining: ([\d,]+)""".toExactRegex()

    private class ParsedCounts(
        val baitCount: Int?,
        val baitText: String?,
        val arrowCount: Int?,
        val arrowText: String?,
    )

    private val EMPTY_COUNTS = ParsedCounts(null, null, null, null)
    private val loreCache = ThreadLocal.withInitial {
        Reference2ObjectLinkedOpenHashMap<ItemLore, ParsedCounts>(MAX_CACHE_SIZE)
    }

    @JvmStatic
    fun getCustomCountText(item: ItemStack): String? {
        val showBait = GeneralFishing.showActualBaitCount
        val showArrows = OtherSettings.showActualArrowCount
        if ((!showBait && !showArrows) || item.isEmpty) return null

        val counts = getParsedCounts(item)
        if (showBait && counts.baitText != null) return counts.baitText
        if (showArrows && counts.arrowText != null) return counts.arrowText
        return null
    }

    fun getRemainingCount(item: ItemStack, type: String): Int? {
        if (item.isEmpty) return null
        val counts = getParsedCounts(item)
        return when (type) {
            "Bait" -> counts.baitCount
            "Arrows" -> counts.arrowCount
            else -> null
        }
    }

    private fun getParsedCounts(item: ItemStack): ParsedCounts {
        val lore = item[DataComponents.LORE] ?: return EMPTY_COUNTS
        val lines = lore.lines
        if (lines.isEmpty()) return EMPTY_COUNTS

        val cache = loreCache.get()
        cache.getAndMoveToLast(lore)?.let { return it }

        var baitCount: Int? = null
        var arrowCount: Int? = null
        for (line in lines) {
            val raw = line.string
            if (!raw.contains("Remaining:")) continue
            val unformatted = ChatFormatting.stripFormatting(raw) ?: raw
            val match = REMAINING_COUNT_REGEX.find(unformatted) ?: continue
            val parsed = match.groupValues[2].replace(",", "").toIntOrNull() ?: continue
            when (match.groupValues[1]) {
                "Bait" -> if (baitCount == null) baitCount = parsed
                "Arrows" -> if (arrowCount == null) arrowCount = parsed
            }
            if (baitCount != null && arrowCount != null) break
        }

        val result = if (baitCount == null && arrowCount == null) {
            EMPTY_COUNTS
        } else {
            ParsedCounts(
                baitCount = baitCount,
                baitText = baitCount?.let(::formatCount),
                arrowCount = arrowCount,
                arrowText = arrowCount?.let(::formatCount),
            )
        }

        if (cache.size >= MAX_CACHE_SIZE) {
            cache.removeFirst()
        }
        cache[lore] = result
        return result
    }

    private fun formatCount(count: Int): String {
        return when {
            count < 1000 -> count.toString()
            count < 10000 -> {
                val tenths = (count + 50) / 100
                val whole = tenths / 10
                val frac = tenths % 10
                if (frac == 0) "${whole}k" else "$whole.${frac}k"
            }
            count < 1_000_000 -> "${count / 1000}k"
            else -> String.format(Locale.US, "%.1fM", count / 1_000_000.0)
        }
    }
}
