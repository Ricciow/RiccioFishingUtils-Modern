package cloud.glitchdev.rfu.feature.mob

import cloud.glitchdev.rfu.config.categories.SeaCreatureConfig
import cloud.glitchdev.rfu.constants.fishing.SeaCreatures
import cloud.glitchdev.rfu.constants.text.TextColor
import cloud.glitchdev.rfu.constants.text.TextEffects
import cloud.glitchdev.rfu.data.mob.SkyblockEntity
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.connection.registerDisconnectEvent
import cloud.glitchdev.rfu.events.managers.connection.registerLocationEvent
import cloud.glitchdev.rfu.events.managers.entity.registerMobDetectEvent
import cloud.glitchdev.rfu.events.managers.entity.registerMobDisposeEvent
import cloud.glitchdev.rfu.events.managers.fishing.registerSeaCreatureCatchEvent
import cloud.glitchdev.rfu.events.managers.lifecycle.registerTickEvent
import cloud.glitchdev.rfu.feature.Feature
import cloud.glitchdev.rfu.feature.RFUFeature
import cloud.glitchdev.rfu.utils.Sounds

@RFUFeature
object RareAlert : Feature {
    private const val GROUPING_TICKS = 2
    private const val FIERY_SCUTTLER = "Fiery Scuttler"
    private const val SCUTTLERS_PER_ALERT = 6
    private var scuttlersSeen = 0
    private var lastEntities = emptySet<SkyblockEntity>()

    override fun onInitialize(scope: EventScope) {
        val pendingEntities = mutableSetOf<SkyblockEntity>()
        var nearbyScuttlerCatches = 0
        var ownScuttlerCatches = 0
        var ticksUntilAlert = 0

        scope.registerSeaCreatureCatchEvent { creature, doubleHook, _, _, _ ->
            if (!SeaCreatureConfig.rareSc.enabled || !creature.rareSCAlert || creature.scName != FIERY_SCUTTLER) {
                return@registerSeaCreatureCatchEvent
            }
            ownScuttlerCatches += if (doubleHook) 2 else 1
            if (ticksUntilAlert == 0) ticksUntilAlert = GROUPING_TICKS
        }

        scope.registerMobDetectEvent { entities ->
            if (!SeaCreatureConfig.rareSc.enabled) return@registerMobDetectEvent
            val rareEntities = entities.filterTo(mutableSetOf()) {
                isAlive(it) && SeaCreatures.get(it.sbName)?.rareSCAlert == true &&
                    !(isFieryScuttler(it) && it.isOwn())
            }
            for (entity in rareEntities - lastEntities) {
                if (pendingEntities.add(entity) && isFieryScuttler(entity)) {
                    if (scuttlersSeen == 0) nearbyScuttlerCatches++
                    scuttlersSeen = (scuttlersSeen + 1) % SCUTTLERS_PER_ALERT
                }
            }
            lastEntities = rareEntities

            if (ticksUntilAlert == 0 && pendingEntities.isNotEmpty()) {
                ticksUntilAlert = GROUPING_TICKS
            }
        }

        scope.registerTickEvent {
            if (ticksUntilAlert == 0) return@registerTickEvent
            ticksUntilAlert--
            if (ticksUntilAlert > 0) return@registerTickEvent

            val alerts = pendingEntities.filter {
                isAlive(it) && (!isFieryScuttler(it) || (nearbyScuttlerCatches > 0 && !it.isOwn()))
            }
            val ownCatch = ownScuttlerCatches > 0
            val counts = alerts.groupingBy { it.sbName }.eachCount().toMutableMap()
            val scuttlerCatches = ownScuttlerCatches + if (FIERY_SCUTTLER in counts) nearbyScuttlerCatches else 0
            if (scuttlerCatches > 0) counts[FIERY_SCUTTLER] = scuttlerCatches
            pendingEntities.clear()
            nearbyScuttlerCatches = 0
            ownScuttlerCatches = 0

            val settings = SeaCreatureConfig.rareSc
            if (!settings.enabled || counts.isEmpty()) return@registerTickEvent

            val hookSubtitle = counts.entries.filter { it.value > 1 }.joinToString { [id, count] ->
                val label = when (count) {
                    2 -> "${TextColor.LIGHT_BLUE}${TextEffects.BOLD}Double Hook!"
                    3 -> "${TextColor.YELLOW}${TextEffects.BOLD}Triple Hook!"
                    4 -> "${TextColor.GOLD}${TextEffects.BOLD}Quadruple Hook!"
                    else -> "${TextColor.LIGHT_RED}${TextEffects.BOLD}WHAT IS GOING ON!!! (${count}x)"
                }
                val styledLabel = "$label${TextEffects.RESET}"
                if (counts.size == 1) styledLabel else "$styledLabel (${displayName(id)})"
            }
            settings.show(*placeholders(counts.keys), subtitleSuffix = hookSubtitle) {
                !scope.isClosed && (ownCatch || alerts.any(::isAlive))
            }
            if (settings.sound) {
                Sounds.playSound("rfu:rare_sc", 1f, settings.volume)
            }
        }

        scope.registerMobDisposeEvent { removed ->
            pendingEntities.removeAll(removed)
            if (lastEntities.isEmpty()) return@registerMobDisposeEvent
            lastEntities = lastEntities - removed
            if (lastEntities.none(::isFieryScuttler)) {
                scuttlersSeen = 0
            }
        }

        fun reset() {
            pendingEntities.clear()
            nearbyScuttlerCatches = 0
            ownScuttlerCatches = 0
            ticksUntilAlert = 0
            lastEntities = emptySet()
            scuttlersSeen = 0
        }

        scope.registerLocationEvent { reset() }
        scope.registerDisconnectEvent { reset() }
    }

    private fun isAlive(entity: SkyblockEntity): Boolean =
        !entity.isRemoved() && (!entity.hasHealth || entity.healthStr != "0")

    private fun isFieryScuttler(entity: SkyblockEntity): Boolean = entity.sbName == FIERY_SCUTTLER

    private fun displayName(id: String): String = SeaCreatures.get(id)?.scDisplayName ?: id

    private fun placeholders(names: Set<String>): Array<Pair<String, Any>> {
        val creature = names.singleOrNull()?.let(SeaCreatures::get)
        val name = names.joinToString(transform = ::displayName)
        val plural = creature?.plural ?: name
        val color = creature?.scDisplayColor?.ifEmpty { "§f" } ?: "§f"
        val style = creature?.style ?: ""
        val article = creature?.article.orEmpty()
        val articleUpper = article.replaceFirstChar { it.uppercaseChar() }
        val mob = creature?.getSingularNameWithArticle() ?: name

        return arrayOf(
            "article" to article, "article_upper" to articleUpper,
            "name" to name, "style" to style, "color" to color,
            "plural" to plural, "mob" to mob, "mobs" to plural
        )
    }
}
