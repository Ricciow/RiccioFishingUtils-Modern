package cloud.glitchdev.rfu.utils.rendering

import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.events.managers.render.LevelRenderContext
import cloud.glitchdev.rfu.utils.rendering.meshes.Text3DLayout
import com.mojang.blaze3d.vertex.VertexConsumer
import net.minecraft.client.Camera
import net.minecraft.client.gui.Font
import net.minecraft.client.renderer.blockentity.BeaconRenderer
import net.minecraft.client.renderer.rendertype.RenderTypes
import net.minecraft.resources.Identifier
import net.minecraft.world.phys.AABB
import net.minecraft.world.phys.Vec3
import org.joml.Matrix4f
import java.awt.Color
import kotlin.math.sqrt

object Render3D {
    val camera : Camera
        get() = mc.gameRenderer.mainCamera()

    fun builder(shape: Shape, context: LevelRenderContext) = Render3DBuilder(shape, context)

    inline fun draw(context: LevelRenderContext, block: LevelRenderContext.() -> Unit) {
        context.apply(block)
    }

    fun renderBeacon(
        location: Vec3,
        color: Color,
        context: LevelRenderContext,
        height: Int = BeaconRenderer.MAX_RENDER_Y
    ) {
        val world = mc.level ?: return
        if (height <= 0) return

        val poses = context.poseStack()
        val relative = location.subtract(camera.position())
        val partialTick = mc.deltaTracker.getGameTimeDeltaPartialTick(false)
        val animationTime = Math.floorMod(world.gameTime, 40L).toFloat() + partialTick
        poses.pushPose()
        try {
            poses.translate(relative.x - 0.5, relative.y, relative.z - 0.5)
            BeaconRenderer.submitBeaconBeam(
                poses, context.submitNodeCollector(), BeaconRenderer.BEAM_LOCATION, 1f, animationTime,
                0, height, color.rgb, BeaconRenderer.SOLID_BEAM_RADIUS, BeaconRenderer.BEAM_GLOW_RADIUS
            )
        } finally {
            poses.popPose()
        }
    }

    internal fun renderCube(
        location: Vec3,
        size: Float,
        color: Color,
        context: LevelRenderContext,
        filled: Boolean = false,
        borderColor: Color? = null,
        lineWidth: Float = 2.0f,
        scaleWithDistance: Boolean = false
    ) {
        if (!size.isFinite() || size <= 0f) return
        val halfSize = size / 2f
        if (!isVisible(AABB(location, location).inflate(halfSize.toDouble()))) return

        val matrixStack = context.poseStack()
        val vecToCube = location.subtract(camera.position())
        matrixStack.pushPose()
        try {
            matrixStack.translate(vecToCube.x, vecToCube.y, vecToCube.z)
            val min = -halfSize

            if (filled) {
                val fillArgb = color.rgb
                context.submitNodeCollector().submitCustomGeometry(matrixStack, RenderTypes.debugQuads()) { pose, buffer ->
                    val matrix = pose.pose()

                    // Bottom and top.
                    drawVertexSolid(buffer, matrix, min, min, min, fillArgb, 0f, -1f, 0f)
                    drawVertexSolid(buffer, matrix, halfSize, min, min, fillArgb, 0f, -1f, 0f)
                    drawVertexSolid(buffer, matrix, halfSize, min, halfSize, fillArgb, 0f, -1f, 0f)
                    drawVertexSolid(buffer, matrix, min, min, halfSize, fillArgb, 0f, -1f, 0f)
                    drawVertexSolid(buffer, matrix, min, halfSize, min, fillArgb, 0f, 1f, 0f)
                    drawVertexSolid(buffer, matrix, min, halfSize, halfSize, fillArgb, 0f, 1f, 0f)
                    drawVertexSolid(buffer, matrix, halfSize, halfSize, halfSize, fillArgb, 0f, 1f, 0f)
                    drawVertexSolid(buffer, matrix, halfSize, halfSize, min, fillArgb, 0f, 1f, 0f)

                    // North and south.
                    drawVertexSolid(buffer, matrix, min, min, min, fillArgb, 0f, 0f, -1f)
                    drawVertexSolid(buffer, matrix, min, halfSize, min, fillArgb, 0f, 0f, -1f)
                    drawVertexSolid(buffer, matrix, halfSize, halfSize, min, fillArgb, 0f, 0f, -1f)
                    drawVertexSolid(buffer, matrix, halfSize, min, min, fillArgb, 0f, 0f, -1f)
                    drawVertexSolid(buffer, matrix, min, min, halfSize, fillArgb, 0f, 0f, 1f)
                    drawVertexSolid(buffer, matrix, halfSize, min, halfSize, fillArgb, 0f, 0f, 1f)
                    drawVertexSolid(buffer, matrix, halfSize, halfSize, halfSize, fillArgb, 0f, 0f, 1f)
                    drawVertexSolid(buffer, matrix, min, halfSize, halfSize, fillArgb, 0f, 0f, 1f)

                    // West and east.
                    drawVertexSolid(buffer, matrix, min, min, min, fillArgb, -1f, 0f, 0f)
                    drawVertexSolid(buffer, matrix, min, min, halfSize, fillArgb, -1f, 0f, 0f)
                    drawVertexSolid(buffer, matrix, min, halfSize, halfSize, fillArgb, -1f, 0f, 0f)
                    drawVertexSolid(buffer, matrix, min, halfSize, min, fillArgb, -1f, 0f, 0f)
                    drawVertexSolid(buffer, matrix, halfSize, min, min, fillArgb, 1f, 0f, 0f)
                    drawVertexSolid(buffer, matrix, halfSize, halfSize, min, fillArgb, 1f, 0f, 0f)
                    drawVertexSolid(buffer, matrix, halfSize, halfSize, halfSize, fillArgb, 1f, 0f, 0f)
                    drawVertexSolid(buffer, matrix, halfSize, min, halfSize, fillArgb, 1f, 0f, 0f)
                }
            }

            val outlineColor = borderColor ?: if (!filled) color else null
            if (outlineColor != null) {
                val finalLineWidth = if (scaleWithDistance) {
                    lineWidth * maxOf(1f, 10f / maxOf(1f, vecToCube.length().toFloat()))
                } else {
                    lineWidth
                }
                val outlineArgb = outlineColor.rgb

                context.submitNodeCollector().submitCustomGeometry(matrixStack, RenderTypes.LINES) { pose, buffer ->
                    val matrix = pose.pose()

                    // Bottom ring
                    drawAxisLine(buffer, matrix, min, min, min,
                        halfSize, min, min, outlineArgb, finalLineWidth, 1f, 0f, 0f)
                    drawAxisLine(buffer, matrix,
                        halfSize, min, min,
                        halfSize, min,
                        halfSize, outlineArgb, finalLineWidth, 0f, 0f, 1f)
                    drawAxisLine(buffer, matrix,
                        halfSize, min,
                        halfSize, min, min,
                        halfSize, outlineArgb, finalLineWidth, -1f, 0f, 0f)
                    drawAxisLine(buffer, matrix, min, min,
                        halfSize, min, min, min, outlineArgb, finalLineWidth, 0f, 0f, -1f)
                    // Top ring
                    drawAxisLine(buffer, matrix, min,
                        halfSize, min,
                        halfSize,
                        halfSize, min, outlineArgb, finalLineWidth, 1f, 0f, 0f)
                    drawAxisLine(buffer, matrix,
                        halfSize,
                        halfSize, min,
                        halfSize,
                        halfSize,
                        halfSize, outlineArgb, finalLineWidth, 0f, 0f, 1f)
                    drawAxisLine(buffer, matrix,
                        halfSize,
                        halfSize,
                        halfSize, min,
                        halfSize,
                        halfSize, outlineArgb, finalLineWidth, -1f, 0f, 0f)
                    drawAxisLine(buffer, matrix, min,
                        halfSize,
                        halfSize, min,
                        halfSize, min, outlineArgb, finalLineWidth, 0f, 0f, -1f)
                    // Vertical edges
                    drawAxisLine(buffer, matrix, min, min, min, min,
                        halfSize, min, outlineArgb, finalLineWidth, 0f, 1f, 0f)
                    drawAxisLine(buffer, matrix, min, min,
                        halfSize, min,
                        halfSize,
                        halfSize, outlineArgb, finalLineWidth, 0f, 1f, 0f)
                    drawAxisLine(buffer, matrix,
                        halfSize, min, min,
                        halfSize,
                        halfSize, min, outlineArgb, finalLineWidth, 0f, 1f, 0f)
                    drawAxisLine(buffer, matrix,
                        halfSize, min,
                        halfSize,
                        halfSize,
                        halfSize,
                        halfSize, outlineArgb, finalLineWidth, 0f, 1f, 0f)
                }
            }
        } finally {
            matrixStack.popPose()
        }
    }

    internal fun renderLine(
        start: Vec3,
        end: Vec3,
        color: Color,
        context: LevelRenderContext,
        lineWidth: Float = 2.0f,
        scaleWithDistance: Boolean = false
    ) {
        val matrixStack = context.poseStack()
        val camPos = camera.position()
        val relStart = start.subtract(camPos)
        val relEnd = end.subtract(camPos)

        val finalLineWidth = if (scaleWithDistance) {
            val mid = relStart.add(relEnd).scale(0.5)
            lineWidth * maxOf(1f, 10f / maxOf(1f, mid.length().toFloat()))
        } else {
            lineWidth
        }
        val argb = color.rgb

        matrixStack.pushPose()
        try {
            context.submitNodeCollector().submitCustomGeometry(matrixStack, RenderTypes.LINES) { pose, buffer ->
                drawLine(
                    buffer,
                    pose.pose(),
                    relStart.x.toFloat(), relStart.y.toFloat(), relStart.z.toFloat(),
                    relEnd.x.toFloat(), relEnd.y.toFloat(), relEnd.z.toFloat(),
                    argb,
                    finalLineWidth
                )
            }
        } finally {
            matrixStack.popPose()
        }
    }

    private fun drawAxisLine(
        buffer: VertexConsumer,
        matrix: Matrix4f,
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        argb: Int,
        lineWidth: Float,
        nx: Float, ny: Float, nz: Float
    ) {
        buffer.addVertex(matrix, x0, y0, z0).setColor(argb).setNormal(nx, ny, nz).setLineWidth(lineWidth)
        buffer.addVertex(matrix, x1, y1, z1).setColor(argb).setNormal(nx, ny, nz).setLineWidth(lineWidth)
    }

    private fun drawLine(
        buffer: VertexConsumer,
        matrix: Matrix4f,
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        argb: Int,
        lineWidth: Float
    ) {
        val dx = x1 - x0
        val dy = y1 - y0
        val dz = z1 - z0
        val len = sqrt(dx * dx + dy * dy + dz * dz)
        val nx = if (len != 0f) dx / len else 1f
        val ny = if (len != 0f) dy / len else 0f
        val nz = if (len != 0f) dz / len else 0f

        drawAxisLine(buffer, matrix, x0, y0, z0, x1, y1, z1, argb, lineWidth, nx, ny, nz)
    }

    internal fun isVisible(bounds: AABB): Boolean {
        return mc.gameRenderer.gameRenderState().levelRenderState.cameraRenderState.cullFrustum.isVisible(bounds)
    }

    private fun drawVertexSolid(
        buffer: VertexConsumer,
        matrix: Matrix4f,
        x: Float, y: Float, z: Float,
        argb: Int,
        nx: Float, ny: Float, nz: Float
    ) {
        buffer.addVertex(matrix, x, y, z)
            .setColor(argb)
            .setNormal(nx, ny, nz)
    }

    fun renderText(
        location: Vec3,
        text: String,
        color: Color,
        context: LevelRenderContext,
        scale: Float = 0.025f,
        seeThrough: Boolean = false,
        dropShadow: Boolean = false,
        backgroundOpacity: Float = 0.25f,
        scaleWithDistance: Boolean = false
    ) {
        if (text.isEmpty()) return

        val matrixStack = context.poseStack()
        val collector = context.submitNodeCollector()
        val vecToText = location.subtract(camera.position())

        val finalScale = if (scaleWithDistance) {
            scale * maxOf(1f, vecToText.length().toFloat() / 10f)
        } else {
            scale
        }

        val font = mc.font
        val layout = Text3DLayout.get(text, font)
        val lines = layout.lines
        val xOffsets = layout.xOffsets
        val backgroundAlpha = (backgroundOpacity * 255).toInt().coerceIn(0, 255)
        val backgroundColorInt = backgroundAlpha shl 24
        // Vanilla backgrounds span y - 1 through y + 9, one pixel more than the font's line height.
        val lineSpacing = font.lineHeight + if (backgroundAlpha > 0) 1 else 0
        val startY = -((lines.size - 1) * lineSpacing) / 2f
        val displayMode = if (seeThrough) Font.DisplayMode.SEE_THROUGH else Font.DisplayMode.NORMAL
        val textRgb = color.rgb

        matrixStack.pushPose()
        try {
            matrixStack.translate(vecToText.x, vecToText.y, vecToText.z)
            //~ if >=26.3 'mulPose' -> 'rotate' {
            matrixStack.rotate(camera.rotation())
            //~}
            matrixStack.scale(finalScale, -finalScale, finalScale)

            for (index in lines.indices) {
                collector.submitText(
                    matrixStack,
                    xOffsets[index],
                    startY + index * lineSpacing,
                    lines[index],
                    dropShadow,
                    displayMode,
                    0xF000F0,
                    textRgb,
                    backgroundColorInt,
                    0
                )
            }
        } finally {
            matrixStack.popPose()
        }
    }

    fun renderPlayerHead(
        location: Vec3,
        skin: Identifier,
        context: LevelRenderContext,
        size: Float = 8f,
        scale: Float = 0.025f,
        showHat: Boolean = true,
        seeThrough: Boolean = false,
        scaleWithDistance: Boolean = false
    ) {
        if (!size.isFinite() || size <= 0f || !scale.isFinite() || scale <= 0f) return
        val poses = context.poseStack()
        val collector = context.submitNodeCollector()
        val relative = location.subtract(camera.position())
        val finalScale = if (scaleWithDistance) {
            scale * maxOf(1f, relative.length().toFloat() / 10f)
        } else {
            scale
        }
        poses.pushPose()
        try {
            poses.translate(relative.x, relative.y, relative.z)
            //~ if >=26.3 'mulPose' -> 'rotate' {
            poses.rotate(camera.rotation())
            //~}
            poses.scale(finalScale, -finalScale, finalScale)
            val halfSize = size / 2f
            val renderType = if (seeThrough) RenderTypes.textSeeThrough(skin) else RenderTypes.text(skin)
            collector.submitCustomGeometry(poses, renderType) { pose, buffer ->
                fun face(u: Float, v: Float, z: Float) {
                    val u0 = u / 64f
                    val v0 = v / 64f
                    val u1 = (u + 8f) / 64f
                    val v1 = (v + 8f) / 64f
                    buffer.addVertex(pose.pose(), -halfSize, halfSize, z).setColor(-1).setUv(u0, v1).setLight(0xF000F0)
                    buffer.addVertex(pose.pose(), halfSize, halfSize, z).setColor(-1).setUv(u1, v1).setLight(0xF000F0)
                    buffer.addVertex(pose.pose(), halfSize, -halfSize, z).setColor(-1).setUv(u1, v0).setLight(0xF000F0)
                    buffer.addVertex(pose.pose(), -halfSize, -halfSize, z).setColor(-1).setUv(u0, v0).setLight(0xF000F0)
                }
                face(8f, 8f, 0f)
                if (showHat) face(40f, 8f, 0.01f)
            }
        } finally {
            poses.popPose()
        }
    }
}
