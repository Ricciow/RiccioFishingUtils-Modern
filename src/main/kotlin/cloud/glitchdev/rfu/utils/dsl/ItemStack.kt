package cloud.glitchdev.rfu.utils.dsl

import gg.essential.universal.utils.toUnformattedString
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.world.item.FishingRodItem
import net.minecraft.world.item.ItemStack

fun ItemStack.hasDescriptionText(text : String) : Boolean {
    if(this.isEmpty) return false
    val lore = this[DataComponents.LORE] ?: return false

    for (line in lore.lines) {
        val plainText = line.toUnformattedString()

        if(plainText.contains(text)) {
            return true
        }
    }

    return false
}

fun ItemStack.isFishingRod() : Boolean {
    return item is FishingRodItem && hasDescriptionText("FISHING ROD")
}

private val ENCHANT_LINE_REGEX = """^.+ ([IVXLCDM]+|\d+)$""".toRegex()

fun ItemStack.getEnchantedBookName() : Component? {
    if (this.isEmpty) return null
    val tag = this[DataComponents.CUSTOM_DATA]?.copyTag() ?: return null
    if (tag.getString("id").orElse(null) != "ENCHANTED_BOOK") return null
    val enchantments = tag.getCompound("enchantments").orElse(null) ?: return null
    if (enchantments.size() != 1) return null

    val line = this[DataComponents.LORE]?.lines?.firstOrNull { line ->
        val plain = line.toUnformattedString().trim()
        plain.isNotEmpty() && plain != "Combinable in Anvil"
    } ?: return null

    if (!ENCHANT_LINE_REGEX.matches(line.toUnformattedString().trim())) return null
    return line.copy().withStyle { it.withBold(false) }
}