package cloud.glitchdev.rfu.utils.rendering.meshes

import cloud.glitchdev.rfu.events.managers.render.LevelRenderContext
import cloud.glitchdev.rfu.utils.rendering.Render3D
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap
import net.minecraft.client.renderer.rendertype.RenderTypes
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import java.awt.Color
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class CylinderMesh(val slices: Int = 32) {
    init {
        require(slices > 0) { "slices must be positive, got $slices" }
    }

    internal val cos: FloatArray = FloatArray(slices + 1)
    internal val sin: FloatArray = FloatArray(slices + 1)
    internal val edgeNx: FloatArray = FloatArray(slices)
    internal val edgeNz: FloatArray = FloatArray(slices)

    init {
        val step = 2.0 * Math.PI / slices
        for (j in 0 until slices) {
            val angle = step * j
            cos[j] = cos(angle).toFloat()
            sin[j] = sin(angle).toFloat()
        }
        cos[slices] = cos[0]
        sin[slices] = sin[0]

        for (j in 0 until slices) {
            val dx = cos[j + 1] - cos[j]
            val dz = sin[j + 1] - sin[j]
            val len = sqrt(dx * dx + dz * dz)
            if (len != 0f) {
                edgeNx[j] = dx / len
                edgeNz[j] = dz / len
            } else {
                edgeNx[j] = 1f
            }
        }
    }

    fun render(
        location: Vec3,
        radius: Float,
        height: Float,
        color: Color,
        context: LevelRenderContext,
        borderColor: Color? = null,
        lineWidth: Float = 2.0f,
        scaleWithDistance: Boolean = false,
        topBorder: Boolean = true,
        bottomBorder: Boolean = true,
    ) {
        val radiusDouble = radius.toDouble()
        val heightDouble = height.toDouble()
        val bounds = AABB(
            location.x - radiusDouble,
            minOf(location.y, location.y + heightDouble),
            location.z - radiusDouble,
            location.x + radiusDouble,
            maxOf(location.y, location.y + heightDouble),
            location.z + radiusDouble,
        )
        if (!Render3D.isVisible(bounds)) return

        val matrixStack = context.poseStack()
        val vecToCylinder = location.subtract(Render3D.camera.position())

        matrixStack.pushPose()
        try {
            matrixStack.translate(vecToCylinder.x, vecToCylinder.y, vecToCylinder.z)

            val fillArgb = color.rgb
            context.submitNodeCollector().submitCustomGeometry(matrixStack, RenderTypes.debugQuads()) { pose, solidBuffer ->
                val matrix = pose.pose()

                for (i in 0 until slices) {
                    val x0 = cos[i] * radius
                    val z0 = sin[i] * radius
                    val x1 = cos[i + 1] * radius
                    val z1 = sin[i + 1] * radius

                    solidBuffer.addVertex(matrix, 0f, height, 0f).setColor(fillArgb).setNormal(0f, 1f, 0f)
                    solidBuffer.addVertex(matrix, x0, height, z0).setColor(fillArgb).setNormal(0f, 1f, 0f)
                    solidBuffer.addVertex(matrix, x1, height, z1).setColor(fillArgb).setNormal(0f, 1f, 0f)
                    solidBuffer.addVertex(matrix, 0f, height, 0f).setColor(fillArgb).setNormal(0f, 1f, 0f)

                    solidBuffer.addVertex(matrix, 0f, 0f, 0f).setColor(fillArgb).setNormal(0f, 1f, 0f)
                    solidBuffer.addVertex(matrix, x1, 0f, z1).setColor(fillArgb).setNormal(0f, 1f, 0f)
                    solidBuffer.addVertex(matrix, x0, 0f, z0).setColor(fillArgb).setNormal(0f, 1f, 0f)
                    solidBuffer.addVertex(matrix, 0f, 0f, 0f).setColor(fillArgb).setNormal(0f, 1f, 0f)

                    solidBuffer.addVertex(matrix, x0, 0f, z0).setColor(fillArgb).setNormal(0f, 1f, 0f)
                    solidBuffer.addVertex(matrix, x1, 0f, z1).setColor(fillArgb).setNormal(0f, 1f, 0f)
                    solidBuffer.addVertex(matrix, x1, height, z1).setColor(fillArgb).setNormal(0f, 1f, 0f)
                    solidBuffer.addVertex(matrix, x0, height, z0).setColor(fillArgb).setNormal(0f, 1f, 0f)
                }
            }

            if (borderColor != null && (topBorder || bottomBorder)) {
                val finalLineWidth = if (scaleWithDistance) {
                    lineWidth * maxOf(1f, 10f / maxOf(1f, vecToCylinder.length().toFloat()))
                } else {
                    lineWidth
                }
                val borderArgb = borderColor.rgb

                context.submitNodeCollector().submitCustomGeometry(matrixStack, RenderTypes.LINES) { pose, lineBuffer ->
                    val matrix = pose.pose()
                    val topY = maxOf(0f, height)
                    val bottomY = minOf(0f, height)

                    for (i in 0 until slices) {
                        val x0 = cos[i] * radius
                        val z0 = sin[i] * radius
                        val x1 = cos[i + 1] * radius
                        val z1 = sin[i + 1] * radius
                        val nx = edgeNx[i]
                        val nz = edgeNz[i]

                        if (topBorder) {
                            lineBuffer.addVertex(matrix, x0, topY, z0).setColor(borderArgb).setNormal(nx, 0f, nz).setLineWidth(finalLineWidth)
                            lineBuffer.addVertex(matrix, x1, topY, z1).setColor(borderArgb).setNormal(nx, 0f, nz).setLineWidth(finalLineWidth)
                        }
                        if (bottomBorder) {
                            lineBuffer.addVertex(matrix, x0, bottomY, z0).setColor(borderArgb).setNormal(nx, 0f, nz).setLineWidth(finalLineWidth)
                            lineBuffer.addVertex(matrix, x1, bottomY, z1).setColor(borderArgb).setNormal(nx, 0f, nz).setLineWidth(finalLineWidth)
                        }
                    }
                }
            }
        } finally {
            matrixStack.popPose()
        }
    }

    companion object {
        private val cache = Int2ObjectOpenHashMap<CylinderMesh>()

        internal fun clearCache() = cache.clear()

        fun of(slices: Int): CylinderMesh =
            cache.get(slices) ?: CylinderMesh(slices).also { cache.put(slices, it) }
    }
}
