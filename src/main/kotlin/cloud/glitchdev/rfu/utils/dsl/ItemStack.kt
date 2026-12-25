package cloud.glitchdev.rfu.utils.dsl

import com.google.common.collect.ImmutableMultimap
import com.mojang.authlib.GameProfile
import com.mojang.authlib.properties.Property
import com.mojang.authlib.properties.PropertyMap
import gg.essential.universal.utils.toUnformattedString
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.world.item.FishingRodItem
import net.minecraft.world.item.ItemStack
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.ResolvableProfile
import java.util.Base64
import java.util.UUID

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

fun createPlayerHeadItemStack(skinTexture: String?): ItemStack? {
    val normalized = skinTexture?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    val decoded = runCatching { Base64.getDecoder().decode(normalized) }.getOrNull() ?: return null
    if (decoded.isEmpty()) return null

    val properties = PropertyMap(
        ImmutableMultimap.of("textures", Property("textures", normalized))
    )
    val profile = GameProfile(
        UUID.nameUUIDFromBytes(normalized.toByteArray(Charsets.UTF_8)),
        "",
        properties
    )
    return ItemStack(Items.PLAYER_HEAD).apply {
        set(DataComponents.PROFILE, ResolvableProfile.createResolved(profile))
    }
}