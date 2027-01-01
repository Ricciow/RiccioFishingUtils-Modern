package cloud.glitchdev.rfu.feature.fishing

import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.config.categories.HotSpotSettings
import cloud.glitchdev.rfu.config.categories.HotSpotSettings.hotspotBorderOpacity
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.fishing.HotSpotEvents
import cloud.glitchdev.rfu.events.managers.render.registerRenderEvent
import cloud.glitchdev.rfu.feature.Feature
import cloud.glitchdev.rfu.feature.RFUFeature
import cloud.glitchdev.rfu.utils.rendering.meshes.CylinderMesh
import cloud.glitchdev.rfu.utils.rendering.Render3D
import cloud.glitchdev.rfu.utils.rendering.Render3DBuilder.Companion.cylinder
import net.minecraft.world.phys.Vec3
import java.awt.Color

@RFUFeature
object HighlightHotSpots : Feature {
    private val hotspotCylinder = CylinderMesh(slices = 32)

    override fun onInitialize(scope: EventScope) {
        scope.registerRenderEvent { context ->
            if (!HotSpotSettings.highlightHotSpots) return@registerRenderEvent

            val world = mc.level ?: return@registerRenderEvent
            val hotspots = HotSpotEvents.getAllHotspots()
            if (hotspots.isEmpty()) return@registerRenderEvent

            Render3D.draw(context) {
                for (hotspot in hotspots) {
                    val rad = if (hotspot.radius > 0) hotspot.radius else continue
                    val surfaceY = HotSpotEvents.getSurfaceY(hotspot, world)
                    val renderPos = Vec3(hotspot.center.x, surfaceY + 0.1, hotspot.center.z)
                    val hotspotType = hotspot.type
                    val darker = hotspotType.darkerColor

                    cylinder(hotspotCylinder) {
                        position = renderPos
                        radius = rad
                        height = -3.0f
                        color = hotspotType.color
                        borderColor = Color(darker.red, darker.green, darker.blue, hotspotBorderOpacity)
                        lineWidth = 3.0f
                        scaleWithDistance = true
                        topBorder = true
                        bottomBorder = false
                    }
                }
            }
        }
    }
}
