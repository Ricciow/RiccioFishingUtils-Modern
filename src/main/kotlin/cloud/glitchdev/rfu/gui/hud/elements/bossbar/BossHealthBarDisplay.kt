package cloud.glitchdev.rfu.gui.hud.elements.bossbar

import cloud.glitchdev.rfu.config.categories.SeaCreatureConfig
import cloud.glitchdev.rfu.gui.hud.AbstractHudElement
import cloud.glitchdev.rfu.gui.hud.HudElement
import cloud.glitchdev.rfu.data.mob.SkyblockEntity
import cloud.glitchdev.rfu.constants.fishing.SeaCreatures
import gg.essential.elementa.components.UIContainer
import gg.essential.elementa.constraints.CenterConstraint
import gg.essential.elementa.constraints.SiblingConstraint
import gg.essential.elementa.dsl.childOf
import gg.essential.elementa.dsl.constrain
import gg.essential.elementa.dsl.percent
import gg.essential.elementa.dsl.pixels
import java.util.Locale
import kotlin.math.max

@HudElement
object BossHealthBarDisplay : AbstractHudElement("bossHealthBar") {
    val entities: MutableSet<SkyblockEntity> = mutableSetOf()
    val bars : MutableList<BossHealthBar> = mutableListOf()

    override val relatedSetting = "Health Bars"
    override val requirement: Boolean
        get() = SeaCreatureConfig.bossHealthBars

    override val isElementActive: Boolean
        get() = entities.any { it.hasHealth }

    val barsContainer = UIContainer().constrain {
        width = (400 * scale).pixels()
        height = (9 * scale).pixels()
    } childOf this

    private fun formatHealthValue(value: Long): String {
        return when {
            value >= 1_000_000_000 -> {
                val billions = value / 1_000_000_000.0
                val formatted = String.format(Locale.ROOT, "%.1f", billions)
                if (formatted.endsWith(".0")) formatted.dropLast(2) + "B" else formatted + "B"
            }
            value >= 1_000_000 -> {
                val millions = value / 1_000_000.0
                val formatted = String.format(Locale.ROOT, "%.1f", millions)
                if (formatted.endsWith(".0")) formatted.dropLast(2) + "M" else formatted + "M"
            }
            value >= 1_000 -> {
                val thousands = value / 1_000.0
                val formatted = String.format(Locale.ROOT, "%.1f", thousands)
                if (formatted.endsWith(".0")) formatted.dropLast(2) + "k" else formatted + "k"
            }
            else -> value.toString()
        }
    }

    override fun onUpdateState() {
        if (isEditing) {
            getOrAddBar(0).forceRendering = true
            bars.forEachIndexed { index, bar ->
                if (index != 0) bar.forceRendering = false
            }
        } else {
            bars.forEach { it.forceRendering = false }
        }

        val mergedInfos = mutableListOf<BossBarEntityInfo>()

        val (toMerge, toNotMerge) = entities.filter { it.hasHealth }.partition { entity ->
            val sc = SeaCreatures.get(entity.sbName)
            sc != null && sc.mergeBossbarHp
        }

        val grouped = toMerge.groupBy { it.sbName }
        grouped.forEach { (sbName, groupEntities) ->
            val count = groupEntities.size
            val totalHealthVal = groupEntities.sumOf { it.health }
            val totalMaxHealthVal = groupEntities.sumOf { it.maxHealth }
            val totalHealth = formatHealthValue(totalHealthVal)
            val totalMaxHealth = formatHealthValue(totalMaxHealthVal)
            val shurikenCount = groupEntities.count { it.isShurikened }
            val outdated = groupEntities.all { it.outdatedNametag() }
            val displayName = SeaCreatures.get(sbName)?.scDisplayName ?: sbName
            
            mergedInfos.add(
                BossBarEntityInfo(
                    sbName = displayName,
                    healthStr = totalHealth,
                    maxHealthStr = totalMaxHealth,
                    health = totalHealthVal,
                    maxHealth = totalMaxHealthVal,
                    shurikenCount = shurikenCount,
                    outdatedNametag = outdated,
                    count = count,
                    showCount = true
                )
            )
        }

        toNotMerge.forEach { entity ->
            val displayName = SeaCreatures.get(entity.sbName)?.scDisplayName ?: entity.sbName
            mergedInfos.add(
                BossBarEntityInfo(
                    sbName = displayName,
                    healthStr = entity.healthStr,
                    maxHealthStr = entity.maxHealthStr,
                    health = entity.health,
                    maxHealth = entity.maxHealth,
                    shurikenCount = if (entity.isShurikened) 1 else 0,
                    outdatedNametag = entity.outdatedNametag(),
                    count = 1,
                    showCount = false
                )
            )
        }

        mergedInfos.forEachIndexed { index, info ->
            val bar = getOrAddBar(index)
            bar.updateInfo(info)
        }

        bars.forEachIndexed { index, bar ->
            bar.updateScale(scale)
            bar.constrain {
                y = SiblingConstraint(2 * scale)
                height = (9 * scale).pixels()
            }

            if(index < mergedInfos.size) return@forEachIndexed
            bar.updateInfo(null)
        }

        barsContainer.constrain {
            width = (400 * scale).pixels()
            if (!isEditing) {
                height = ((2 * (max(mergedInfos.size-1, 0)) + 9 * (mergedInfos.size)) * scale).pixels()
            } else {
                height = ((2 * (max(mergedInfos.size-1, 0)) + 9 * (max(mergedInfos.size, 1))) * scale).pixels()
            }
        }
    }

    private fun getOrAddBar(index : Int) : BossHealthBar {
        val bar = bars.getOrElse(index) {
            val bossBar = BossHealthBar(null)
            bars.add(bossBar)
            bossBar.constrain {
                x = CenterConstraint()
                y = SiblingConstraint(2 * scale)
                width = 100.percent()
                height = (9 * scale).pixels()
            } childOf barsContainer
        }

        return bar
    }

    fun updateEntities(entities : Set<SkyblockEntity>) {
        if (this.entities == entities) return
        this.entities.clear()
        this.entities.addAll(entities)
        updateState()
    }
}
