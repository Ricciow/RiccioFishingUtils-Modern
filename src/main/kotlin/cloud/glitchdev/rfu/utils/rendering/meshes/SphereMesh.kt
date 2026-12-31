package cloud.glitchdev.rfu.utils.rendering.meshes

import cloud.glitchdev.rfu.events.managers.render.LevelRenderContext
import cloud.glitchdev.rfu.utils.rendering.Render3D
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap
import net.minecraft.client.renderer.rendertype.RenderTypes
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import java.awt.Color
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

class SphereMesh(val stacks: Int = 16, val slices: Int = 16) {
    init {
        require(stacks > 0) { "stacks must be positive, got $stacks" }
        require(slices > 0) { "slices must be positive, got $slices" }
    }

    private val ring = CylinderMesh.of(slices)
    private val latY = FloatArray(stacks + 1)
    private val latR = FloatArray(stacks + 1)
    private val merDr = FloatArray(stacks)
    private val merDy = FloatArray(stacks)

    init {
        for (i in 0..stacks) {
            val lat = Math.PI * (-0.5 + i.toDouble() / stacks)
            latY[i] = sin(lat).toFloat()
            latR[i] = cos(lat).toFloat()
        }
        for (i in 0 until stacks) {
            val dr = latR[i + 1] - latR[i]
            val dy = latY[i + 1] - latY[i]
            val len = sqrt(dr * dr + dy * dy)
            if (len != 0f) {
                merDr[i] = dr / len
                merDy[i] = dy / len
            } else {
                merDy[i] = 1f
            }
        }
    }

    fun render(
        location: Vec3,
        radius: Float,
        color: Color,
        context: LevelRenderContext,
        lineWidth: Float = 2.0f,
        filled: Boolean = false,
        borderColor: Color? = null,
        scaleWithDistance: Boolean = false,
    ) {
        if (!filled && borderColor == null) return
        val radiusDouble = radius.toDouble()
        val bounds = AABB(
            location.x - radiusDouble,
            location.y - radiusDouble,
            location.z - radiusDouble,
            location.x + radiusDouble,
            location.y + radiusDouble,
            location.z + radiusDouble,
        )
        if (!Render3D.isVisible(bounds)) return

        val matrixStack = context.poseStack()
        val vecToSphere = location.subtract(Render3D.camera.position())

        matrixStack.pushPose()
        try {
            matrixStack.translate(vecToSphere.x, vecToSphere.y, vecToSphere.z)

            if (filled) {
                val fillArgb = color.rgb
                context.submitNodeCollector().submitCustomGeometry(matrixStack, RenderTypes.debugQuads()) { pose, buffer ->
                    val matrix = pose.pose()
                    val lngCos = ring.cos
                    val lngSin = ring.sin

                    for (i in 0 until stacks) {
                        val ny0 = latY[i]
                        val nr0 = latR[i]
                        val py0 = ny0 * radius
                        val pr0 = nr0 * radius

                        val ny1 = latY[i + 1]
                        val nr1 = latR[i + 1]
                        val py1 = ny1 * radius
                        val pr1 = nr1 * radius

                        for (j in 0 until slices) {
                            val c0 = lngCos[j]
                            val s0 = lngSin[j]
                            val c1 = lngCos[j + 1]
                            val s1 = lngSin[j + 1]

                            buffer.addVertex(matrix, c0 * pr0, py0, s0 * pr0).setColor(fillArgb).setNormal(c0 * nr0, ny0, s0 * nr0)
                            buffer.addVertex(matrix, c1 * pr0, py0, s1 * pr0).setColor(fillArgb).setNormal(c1 * nr0, ny0, s1 * nr0)
                            buffer.addVertex(matrix, c1 * pr1, py1, s1 * pr1).setColor(fillArgb).setNormal(c1 * nr1, ny1, s1 * nr1)
                            buffer.addVertex(matrix, c0 * pr1, py1, s0 * pr1).setColor(fillArgb).setNormal(c0 * nr1, ny1, s0 * nr1)
                        }
                    }
                }
            }

            if (borderColor != null) {
                val finalLineWidth = if (scaleWithDistance) {
                    lineWidth * maxOf(1f, 10f / maxOf(1f, vecToSphere.length().toFloat()))
                } else {
                    lineWidth
                }
                val borderArgb = borderColor.rgb

                context.submitNodeCollector().submitCustomGeometry(matrixStack, RenderTypes.LINES) { pose, buffer ->
                    val matrix = pose.pose()
                    val lngCos = ring.cos
                    val lngSin = ring.sin
                    val edgeNx = ring.edgeNx
                    val edgeNz = ring.edgeNz

                    for (i in 0 until stacks) {
                        val py0 = latY[i] * radius
                        val pr0 = latR[i] * radius
                        val py1 = latY[i + 1] * radius
                        val pr1 = latR[i + 1] * radius
                        val mDr = merDr[i]
                        val mDy = merDy[i]

                        for (j in 0 until slices) {
                            val c0 = lngCos[j]
                            val s0 = lngSin[j]
                            val mx = c0 * mDr
                            val mz = s0 * mDr
                            buffer.addVertex(matrix, c0 * pr0, py0, s0 * pr0).setColor(borderArgb).setNormal(mx, mDy, mz).setLineWidth(finalLineWidth)
                            buffer.addVertex(matrix, c0 * pr1, py1, s0 * pr1).setColor(borderArgb).setNormal(mx, mDy, mz).setLineWidth(finalLineWidth)

                            if (i > 0) {
                                val c1 = lngCos[j + 1]
                                val s1 = lngSin[j + 1]
                                val pnx = edgeNx[j]
                                val pnz = edgeNz[j]
                                buffer.addVertex(matrix, c0 * pr0, py0, s0 * pr0).setColor(borderArgb).setNormal(pnx, 0f, pnz).setLineWidth(finalLineWidth)
                                buffer.addVertex(matrix, c1 * pr0, py0, s1 * pr0).setColor(borderArgb).setNormal(pnx, 0f, pnz).setLineWidth(finalLineWidth)
                            }
                        }
                    }
                }
            }
        } finally {
            matrixStack.popPose()
        }
    }

    companion object {
        private val cache = Long2ObjectOpenHashMap<SphereMesh>()

        internal fun clearCache() = cache.clear()

        fun of(stacks: Int, slices: Int): SphereMesh {
            val key = (stacks.toLong() shl 32) or (slices.toLong() and 0xFFFF_FFFFL)
            return cache.get(key) ?: SphereMesh(stacks, slices).also { cache.put(key, it) }
        }
    }
}
