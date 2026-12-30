package cloud.glitchdev.rfu.utils

import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.config.categories.GeneralFishing
import cloud.glitchdev.rfu.config.categories.OtherSettings
import cloud.glitchdev.rfu.utils.dsl.removeFormatting
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.component.ItemLore
import java.util.Locale

object ItemCountUtils {
    private const val MAX_CACHE_SIZE = 512
    private const val BAIT_PREFIX = "Bait Remaining: "
    private const val ARROWS_PREFIX = "Arrows Remaining: "

    @Volatile
    var showActualBaitCount: Boolean = GeneralFishing.showActualBaitCount
    @Volatile
    var showActualArrowCount: Boolean = OtherSettings.showActualArrowCount

    private class ParsedCounts(
        val baitCount: Int?,
        val baitText: String?,
        val arrowCount: Int?,
        val arrowText: String?,
    )

    private val EMPTY_COUNTS = ParsedCounts(null, null, null, null)
    private val loreCache = Reference2ObjectOpenHashMap<ItemLore, ParsedCounts>(MAX_CACHE_SIZE)

    @JvmStatic
    fun getCustomCountText(item: ItemStack): String? {
        val showBait = showActualBaitCount
        val showArrows = showActualArrowCount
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

        val useCache = mc.isSameThread
        if (useCache) {
            loreCache[lore]?.let { return it }
        }

        val result = parseLore(lines)

        if (useCache) {
            if (loreCache.size >= MAX_CACHE_SIZE) {
                loreCache.clear()
            }
            loreCache[lore] = result
        }
        return result
    }

    private fun parseLore(lines: List<Component>): ParsedCounts {
        var baitCount: Int? = null
        var arrowCount: Int? = null
        for (line in lines) {
            val raw = line.string
            if (!raw.contains("Remaining:")) continue
            val unformatted = raw.removeFormatting()
            when {
                baitCount == null && unformatted.startsWith(BAIT_PREFIX) -> {
                    baitCount = parseCommaInt(unformatted, BAIT_PREFIX.length)
                }
                arrowCount == null && unformatted.startsWith(ARROWS_PREFIX) -> {
                    arrowCount = parseCommaInt(unformatted, ARROWS_PREFIX.length)
                }
            }
            if (baitCount != null && arrowCount != null) break
        }

        return if (baitCount == null && arrowCount == null) {
            EMPTY_COUNTS
        } else {
            ParsedCounts(
                baitCount = baitCount,
                baitText = baitCount?.let(::formatCount),
                arrowCount = arrowCount,
                arrowText = arrowCount?.let(::formatCount),
            )
        }
    }

    private fun parseCommaInt(text: String, startIndex: Int): Int? {
        if (startIndex >= text.length) return null
        var value = 0L
        var hasDigit = false
        for (i in startIndex until text.length) {
            val c = text[i]
            when {
                c in '0'..'9' -> {
                    hasDigit = true
                    value = value * 10 + (c - '0')
                    if (value > Int.MAX_VALUE) return null
                }
                c == ',' -> continue
                else -> return null
            }
        }
        return if (hasDigit) value.toInt() else null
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
