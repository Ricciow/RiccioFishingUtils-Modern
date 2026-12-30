package cloud.glitchdev.rfu.achievement.types

import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.achievement.BaseAchievement
import cloud.glitchdev.rfu.constants.skyblock.Dyes
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.inventory.registerContainerOpenEvent
import cloud.glitchdev.rfu.events.managers.loot.registerDyeDropEvent
import cloud.glitchdev.rfu.utils.Coroutines
import cloud.glitchdev.rfu.utils.dsl.toUnformattedString
import kotlinx.coroutines.Job
import net.minecraft.core.component.DataComponents
import net.minecraft.world.item.ItemStack

abstract class DyeAchievement(val dye: Dyes) : BaseAchievement() {
    override fun setupListeners(scope: EventScope) {
        var pendingCompletion: Job? = null
        scope.onClose {
            pendingCompletion?.cancel()
            pendingCompletion = null
        }

        scope.registerDyeDropEvent { dyeDrop, _, _ ->
            if (dyeDrop == dye && pendingCompletion == null) {
                pendingCompletion = Coroutines.setTimeout(100) {
                    mc.execute {
                        if (pendingCompletion != null) complete()
                    }
                }
            }
        }

        scope.registerContainerOpenEvent { containerName, _, items ->
            if (hasDroppedInDyeGuide(containerName, items, dye)) {
                complete()
            }
        }
    }

    companion object {
        private val DROPPED_REGEX = """You've dropped: (\d+)""".toRegex()
        private val DYE_GUIDE_REGEX = """\(\d+/\d+\) Dye Guide""".toRegex()

        fun hasDroppedInDyeGuide(containerName: String, items: List<ItemStack>, dye: Dyes): Boolean {
            if (!DYE_GUIDE_REGEX.matches(containerName)) return false
            val item = items.find { it.hoverName.toUnformattedString() == dye.dyeName } ?: return false
            val lore = item[DataComponents.LORE] ?: return false

            for (line in lore.lines) {
                val match = DROPPED_REGEX.find(line.toUnformattedString()) ?: continue
                val count = match.groupValues[1].toIntOrNull() ?: 0
                return count > 0
            }
            return false
        }
    }
}
