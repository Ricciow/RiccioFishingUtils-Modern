package cloud.glitchdev.rfu.utils.dsl

import cloud.glitchdev.rfu.mixin.CustomDataAccessor
import com.google.common.collect.ImmutableMultimap
import com.mojang.authlib.GameProfile
import com.mojang.authlib.properties.Property
import com.mojang.authlib.properties.PropertyMap
import net.minecraft.core.component.DataComponents
import net.minecraft.nbt.CompoundTag
import net.minecraft.network.chat.Component
import net.minecraft.util.StringDecomposer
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

@Suppress("CAST_NEVER_SUCCEEDS")
private fun ItemStack.customDataTag(): CompoundTag? {
    val customData = this[DataComponents.CUSTOM_DATA] ?: return null
    return (customData as CustomDataAccessor).`rfu$getTag`()
}

private fun ItemStack.skyblockString(key: String): String? {
    if (this.isEmpty) return null
    val tag = customDataTag() ?: return null
    val extraAttributes = tag.getCompound("ExtraAttributes").orElse(null)
    return extraAttributes?.getString(key)?.orElse(null)?.takeIf { it.isNotBlank() }
        ?: tag.getString(key).orElse(null)?.takeIf { it.isNotBlank() }
}

fun ItemStack.skyblockId(): String? = skyblockString("id")
fun ItemStack.skyblockUuid(): String? = skyblockString("uuid")
fun ItemStack.skyblockDye(): String? = skyblockString("dye_item")

private fun ItemStack.skyblockAttributes(): CompoundTag? {
    val tag = customDataTag() ?: return null
    return tag.getCompound("ExtraAttributes").orElse(tag)
}

private val BOBBIN_TIME_REGEX = Regex("""\bBobbin['’]\s*Time\s+(III|IV|V|3|4|5)\b""", RegexOption.IGNORE_CASE)

fun ItemStack.bobbinTimeLevel(): Int {
    if (this.isEmpty) return 0

    val enchantments = skyblockAttributes()?.getCompound("enchantments")?.orElse(null)
    val dataLevel = enchantments?.getInt("ultimate_bobbin_time")?.orElse(null)
    if (dataLevel != null && dataLevel in 3..5) return dataLevel

    val lore = this[DataComponents.LORE] ?: return 0
    for (line in lore.lines) {
        val match = BOBBIN_TIME_REGEX.find(StringDecomposer.getPlainText(line)) ?: continue
        return when (match.groupValues[1].uppercase()) {
            "III", "3" -> 3
            "IV", "4" -> 4
            else -> 5
        }
    }
    return 0
}

private val ENCHANT_LINE_REGEX = """^.+ ([IVXLCDM]+|\d+)$""".toRegex()

fun ItemStack.getEnchantedBookName() : Component? {
    if (this.isEmpty) return null
    val tag = customDataTag() ?: return null
    if (tag.getString("id").orElse(null) != "ENCHANTED_BOOK") return null
    val enchantments = tag.getCompound("enchantments").orElse(null) ?: return null
    if (enchantments.size() != 1) return null

    val lore = this[DataComponents.LORE] ?: return null
    for (line in lore.lines) {
        val plain = line.toUnformattedString().trim()
        if (plain.isEmpty() || plain == "Combinable in Anvil") continue
        if (!ENCHANT_LINE_REGEX.matches(plain)) return null
        return line.copy().withStyle { it.withBold(false) }
    }
    return null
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