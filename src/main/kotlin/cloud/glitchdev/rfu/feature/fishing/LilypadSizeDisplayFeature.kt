package cloud.glitchdev.rfu.feature.fishing

import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.config.categories.LotusAtollSettings
import cloud.glitchdev.rfu.constants.fishing.FishingIslands
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.connection.registerDisconnectEvent
import cloud.glitchdev.rfu.events.managers.connection.registerJoinEvent
import cloud.glitchdev.rfu.events.managers.connection.registerLocationEvent
import cloud.glitchdev.rfu.events.managers.entity.registerEntityAddedEvent
import cloud.glitchdev.rfu.events.managers.entity.registerEntityDataEvent
import cloud.glitchdev.rfu.events.managers.entity.registerEntityRemovedEvent
import cloud.glitchdev.rfu.events.managers.render.registerRenderEvent
import cloud.glitchdev.rfu.feature.Feature
import cloud.glitchdev.rfu.feature.RFUFeature
import cloud.glitchdev.rfu.utils.World
import cloud.glitchdev.rfu.utils.rendering.Render3D
import cloud.glitchdev.rfu.utils.rendering.Render3DBuilder.Companion.text
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.world.entity.Display
import net.minecraft.world.entity.Entity
import net.minecraft.world.item.Items
import net.minecraft.world.phys.Vec3
import java.awt.Color
import kotlin.math.abs
import kotlin.math.roundToInt

@RFUFeature
object LilypadSizeDisplayFeature : Feature {
    private val trackedLilypads = Int2ObjectOpenHashMap<TrackedLilypad>()
    private var seededLevel: ClientLevel? = null

    private class TrackedLilypad(
        val entity: Display.ItemDisplay,
        var lastPos: Vec3,
        var lastScale: Float,
        var lastChangeTime: Long
    )

    private fun clearTracked() {
        trackedLilypads.clear()
        seededLevel = null
    }

    private fun trackEntity(entity: Entity) {
        if (World.island != FishingIslands.ATOLL) return
        if (entity !is Display.ItemDisplay) return

        if (entity.isRemoved || entity.itemStack.item != Items.LILY_PAD) {
            trackedLilypads.remove(entity.id)
            return
        }

        val existing = trackedLilypads.get(entity.id)
        if (existing != null && existing.entity === entity) return

        val scale = entity.renderState()?.transformation()?.get(1.0f)?.scale()?.x() ?: Float.NaN
        trackedLilypads.put(entity.id, TrackedLilypad(entity, entity.position(), scale, 0L))
    }

    private fun seedExistingIfNeeded(world: ClientLevel) {
        if (seededLevel === world) return
        trackedLilypads.clear()
        seededLevel = world
        for (entity in world.entitiesForRendering()) {
            if (entity is Display.ItemDisplay && !entity.isRemoved && entity.itemStack.item == Items.LILY_PAD) {
                val scale = entity.renderState()?.transformation()?.get(1.0f)?.scale()?.x() ?: Float.NaN
                trackedLilypads.put(entity.id, TrackedLilypad(entity, entity.position(), scale, 0L))
            }
        }
    }

    override fun onInitialize(scope: EventScope) {
        scope.onClose { clearTracked() }
        scope.registerLocationEvent { clearTracked() }
        scope.registerJoinEvent { clearTracked() }
        scope.registerDisconnectEvent { clearTracked() }

        scope.registerEntityAddedEvent { entity -> trackEntity(entity) }
        scope.registerEntityDataEvent { entity -> trackEntity(entity) }
        scope.registerEntityRemovedEvent { entityId -> trackedLilypads.remove(entityId) }

        scope.registerRenderEvent { context ->
            if (!LotusAtollSettings.lilypadSizeDisplay) return@registerRenderEvent
            if (World.island != FishingIslands.ATOLL) {
                if (!trackedLilypads.isEmpty()) clearTracked()
                return@registerRenderEvent
            }

            val world = mc.level ?: return@registerRenderEvent
            seedExistingIfNeeded(world)
            if (trackedLilypads.isEmpty()) return@registerRenderEvent

            val now = System.currentTimeMillis()
            var hasVisible = false

            val iterator = trackedLilypads.values.iterator()
            while (iterator.hasNext()) {
                val state = iterator.next()
                val entity = state.entity
                if (entity.isRemoved || entity.level() !== world || entity.itemStack.item != Items.LILY_PAD) {
                    iterator.remove()
                    continue
                }

                val renderState = entity.renderState() ?: continue
                val currentPos = entity.position()
                val currentScale = renderState.transformation().get(1.0f).scale().x()

                if (state.lastScale.isNaN()) {
                    state.lastPos = currentPos
                    state.lastScale = currentScale
                } else {
                    val posChanged = currentPos.distanceToSqr(state.lastPos) > 0.0001
                    val scaleChanged = abs(currentScale - state.lastScale) > 0.0001
                    if (posChanged || scaleChanged) {
                        state.lastPos = currentPos
                        state.lastScale = currentScale
                        state.lastChangeTime = now
                    }
                }

                if (now - state.lastChangeTime < 5000L) {
                    hasVisible = true
                }
            }

            if (!hasVisible) return@registerRenderEvent

            Render3D.draw(context) {
                val tickDelta = mc.deltaTracker.getGameTimeDeltaPartialTick(true)

                for (state in trackedLilypads.values) {
                    if (now - state.lastChangeTime >= 5000L || state.lastScale.isNaN()) continue
                    val entity = state.entity
                    val percentage = ((state.lastScale - 0.6f) / (8.0f - 0.6f) * 100f).coerceIn(0f, 100f)
                    val percentageText = "§a${percentage.roundToInt()}%"

                    val entityPos = entity.getPosition(tickDelta)
                    val textLoc = entityPos.add(0.0, entity.bbHeight.toDouble() + 0.5, 0.0)

                    text {
                        position = textLoc
                        text = percentageText
                        color = Color.WHITE
                        scale = 0.025f
                        seeThrough = false
                        backgroundOpacity = 0.4f
                    }
                }
            }
        }
    }
}
