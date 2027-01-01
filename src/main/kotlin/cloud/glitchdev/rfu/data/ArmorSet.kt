package cloud.glitchdev.rfu.data

import cloud.glitchdev.rfu.utils.dsl.bobbinTimeLevel
import cloud.glitchdev.rfu.utils.dsl.hasDescriptionText
import cloud.glitchdev.rfu.utils.dsl.skyblockDye
import cloud.glitchdev.rfu.utils.dsl.skyblockId
import cloud.glitchdev.rfu.utils.dsl.skyblockUuid
import cloud.glitchdev.rfu.utils.dsl.toUnformattedString
import net.minecraft.core.component.DataComponents
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.contents.PlainTextContents
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack

data class ArmorSet(
    val head: ItemStack = ItemStack.EMPTY,
    val chest: ItemStack = ItemStack.EMPTY,
    val legs: ItemStack = ItemStack.EMPTY,
    val feet: ItemStack = ItemStack.EMPTY
) {
    val items: List<ItemStack> by lazy { listOf(head, chest, legs, feet) }

    val isEmpty: Boolean by lazy { items.all { it.isEmpty } }

    val isWearingAnyArmor: Boolean by lazy { items.any { !it.isEmpty } }

    val isWearingFishingArmor: Boolean by lazy {
        items.any { armorPiece ->
            if (armorPiece.isEmpty) return@any false
            val lore = armorPiece[DataComponents.LORE] ?: return@any false
            lore.lines.any { line ->
                val plainText = line.toUnformattedString()
                fishingStatsKeywords.any { keyword ->
                    plainText.contains(keyword, ignoreCase = true)
                }
            }
        }
    }

    val isWearingTrophyHunterArmor: Boolean by lazy {
        items.count { item ->
            !item.isEmpty && item.hasDescriptionText("Tiered Bonus: Peace Treaty")
        } >= 2
    }

    val isWearingTikiMask: Boolean by lazy {
        if (head.isEmpty) return@lazy false
        if (head.skyblockId() == "TIKI_MASK") return@lazy true
        val headName = (head.customName ?: head.hoverName).toUnformattedString()
        headName.contains("Tiki Mask", ignoreCase = true)
    }

    val hasBobbinTimeArmor: Boolean by lazy { bobbinTimeRate > 0.0 }

    private val bobbinTimeLevels: List<Int> by lazy { items.map(ItemStack::bobbinTimeLevel) }

    val bobbinTimeRate: Double by lazy {
        bobbinTimeLevels.sumOf { level ->
            when (level) {
                3 -> 0.006
                4 -> 0.008
                5 -> 0.01
                else -> 0.0
            }
        }
    }

    val isWearingBlazeArmorSet: Boolean by lazy {
        val headName = head.customName?.toUnformattedString() ?: ""
        val chestName = chest.customName?.toUnformattedString() ?: ""
        val legsName = legs.customName?.toUnformattedString() ?: ""
        val feetName = feet.customName?.toUnformattedString() ?: ""

        headName.contains("Blaze Helmet") &&
                chestName.contains("Blaze Chestplate") &&
                legsName.contains("Blaze Leggings") &&
                feetName.contains("Blaze Boots")
    }

    val isWearingFrozenBlazeSet: Boolean by lazy {
        fun nameOf(stack: ItemStack): String =
            if (stack.isEmpty) "" else (stack.customName ?: stack.hoverName).toUnformattedString()

        nameOf(head).contains("Frozen Blaze Helmet") &&
                nameOf(chest).contains("Frozen Blaze Chestplate") &&
                nameOf(legs).contains("Frozen Blaze Leggings") &&
                nameOf(feet).contains("Frozen Blaze Boots")
    }

    val isWearingMagmaLord10StarredSet: Boolean by lazy {
        items.all { item ->
            val customName = item.customName ?: return@all false
            customName.toUnformattedString().contains("Magma Lord") && is10Starred(customName)
        }
    }

    val trophyHunterArmorTier: Int by lazy {
        val slots = listOf(
            head to "Hunter Helmet",
            chest to "Hunter Chestplate",
            legs to "Hunter Leggings",
            feet to "Hunter Boots"
        )
        var minTier = 4
        var hasFullSet = true
        for (pair in slots) {
            val item = pair.first
            val expectedPieceName = pair.second
            val customName = item.customName?.toUnformattedString() ?: run {
                hasFullSet = false
                break
            }
            if (!customName.contains(expectedPieceName)) {
                hasFullSet = false
                break
            }
            val tier = when {
                customName.contains("Diamond Hunter") -> 4
                customName.contains("Gold Hunter") -> 3
                customName.contains("Silver Hunter") -> 2
                customName.contains("Bronze Hunter") -> 1
                else -> 0
            }
            if (tier == 0) {
                hasFullSet = false
                break
            }
            if (tier < minTier) minTier = tier
        }
        if (hasFullSet) minTier else 0
    }

    fun getValidBobbinCount(minLevel: Int): Int = bobbinTimeLevels.count { it > 0 && it >= minLevel }

    operator fun get(slot: EquipmentSlot): ItemStack = when (slot) {
        EquipmentSlot.HEAD -> head
        EquipmentSlot.CHEST -> chest
        EquipmentSlot.LEGS -> legs
        EquipmentSlot.FEET -> feet
        else -> ItemStack.EMPTY
    }

    fun withPiece(slot: EquipmentSlot, item: ItemStack): ArmorSet {
        val old = this[slot]
        if (ItemStack.matches(old, item) || isSameDyedPiece(old, item)) return this
        return when (slot) {
            EquipmentSlot.HEAD -> copy(head = item.copy())
            EquipmentSlot.CHEST -> copy(chest = item.copy())
            EquipmentSlot.LEGS -> copy(legs = item.copy())
            EquipmentSlot.FEET -> copy(feet = item.copy())
            else -> this
        }
    }

    companion object {
        private fun isSameDyedPiece(old: ItemStack, item: ItemStack): Boolean {
            if (old.isEmpty || item.isEmpty) return false
            if (old.skyblockDye() == null) return false
            val oldUuid = old.skyblockUuid() ?: return false
            val newUuid = item.skyblockUuid()
            if (newUuid != null) return newUuid == oldUuid

            return old.item == item.item &&
                    item[DataComponents.CUSTOM_DATA] == null &&
                    item.has(DataComponents.DYED_COLOR) &&
                    item.customName == null &&
                    item[DataComponents.LORE]?.lines.isNullOrEmpty()
        }

        private val fishingStatsKeywords = arrayOf(
            "Fishing Speed",
            "Trophy Chance",
            "Treasure Chance",
            "Double Hook Chance",
            "Sea Creature Chance"
        )

        private const val STAR_COLOR = 0xFF55FF
        private const val STAR_STRING = "✪✪✪✪✪"

        fun fromPlayer(player: Player?): ArmorSet {
            if (player == null) return ArmorSet()
            return ArmorSet(
                head = player.getItemBySlot(EquipmentSlot.HEAD).copy(),
                chest = player.getItemBySlot(EquipmentSlot.CHEST).copy(),
                legs = player.getItemBySlot(EquipmentSlot.LEGS).copy(),
                feet = player.getItemBySlot(EquipmentSlot.FEET).copy()
            )
        }

        private fun is10Starred(component: Component): Boolean {
            return component.siblings.any { part ->
                val contents = part.contents
                contents is PlainTextContents.LiteralContents &&
                        contents.text.trim() == STAR_STRING &&
                        part.style.color?.value == STAR_COLOR
            }
        }
    }
}
