package cloud.glitchdev.rfu.gui.components.elementa

import com.mojang.blaze3d.systems.RenderSystem
import gg.essential.elementa.ElementaVersion
import gg.essential.elementa.UIComponent
import gg.essential.elementa.components.Window
import gg.essential.elementa.dsl.childOf
import gg.essential.elementa.dsl.constrain
import gg.essential.elementa.dsl.percent
import gg.essential.elementa.effects.Effect
import gg.essential.elementa.renderer.ElementaExtractor
import gg.essential.elementa.renderer.ElementaRenderer
import gg.essential.universal.UGraphics
import gg.essential.universal.render.UGpuFormat
import gg.essential.universal.render.UGpuTexture
import gg.essential.universal.render.UGpuTextureView
import net.minecraft.client.gui.render.TextureSetup
import net.minecraft.client.renderer.state.gui.BlitRenderState
import org.joml.Matrix3x2f
//? if >=26.3 {
import com.mojang.renderpearl.api.textures.FilterMode
//?} else {
/*import com.mojang.blaze3d.textures.FilterMode
*///?}
//? if >=26.4 {
import net.minecraft.client.gui.GuiPipeline
//?} else {
/*import net.minecraft.client.renderer.RenderPipelines
*///?}

/** Composites an interactive Elementa overlay above earlier vanilla draws, such as the player model. */
internal class VanillaForegroundEffect(
    private val isEnabled: () -> Boolean = { true },
) : Effect(), AutoCloseable {
    private var capturing = false
    private var pushedScissor = false
    private var renderer: ElementaRenderer? = null
    private var textureView: UGpuTextureView? = null
    private val captureWindow = Window(ElementaVersion.V11).also { window ->
        object : UIComponent() {
            override fun extractComponent(extractor: ElementaExtractor) {
                boundComponent.extract(extractor)
            }
        }.constrain {
            width = 100.percent()
            height = 100.percent()
        } childOf window
    }

    override fun extractBefore(extractor: ElementaExtractor) {
        if (capturing || !isEnabled()) return
        capturing = true
        val state = try {
            captureWindow.extractRenderState()
        } finally {
            capturing = false
        }
        VanillaOverlayRenderer.submit { context, _, _ ->
            val width = state.screenWidth
            val height = state.screenHeight
            if (width <= 0 || height <= 0) return@submit
            val target = getTextureView(width, height)
            val activeRenderer = renderer ?: ElementaRenderer().also { renderer = it }
            activeRenderer.renderToTexture(target, 0, 0, 0, 0, width, height, state)

            context.nextStratum()
            val texture = TextureSetup.singleTexture(
                UGraphics.getPlatformAdapter().textureView(target),
                RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST)
            )
            context.guiRenderState.addGuiElement(
                BlitRenderState(
                    //? if >=26.4 {
                    GuiPipeline.TEXTURED_PREMULTIPLIED_ALPHA,
                    //?} else {
                    /*RenderPipelines.GUI_TEXTURED_PREMULTIPLIED_ALPHA,
                    *///?}
                    texture, Matrix3x2f(context.pose()),
                    0, 0, context.guiWidth(), context.guiHeight(),
                    0f, 1f, 1f, 0f, -1, null
                )
            )
        }
        // Its tree stays mounted for input, but only the foreground pass draws it.
        extractor.pushScissor(0, 0, 0, 0)
        pushedScissor = true
    }

    override fun extractAfter(extractor: ElementaExtractor) {
        if (pushedScissor) {
            pushedScissor = false
            extractor.popScissor()
        }
    }

    private fun getTextureView(width: Int, height: Int): UGpuTextureView {
        textureView?.let {
            if (it.texture.width == width && it.texture.height == height) return it
            it.texture.close()
            it.close()
        }
        val device = UGraphics.getDevice()
        val texture = device.createTexture(
            null, UGpuTexture.Usage.TEXTURE_BINDING + UGpuTexture.Usage.RENDER_ATTACHMENT,
            UGpuFormat.DEFAULT_RGBA, width, height, 1,
        )
        return device.createTextureView(texture, 0, 1).also { textureView = it }
    }

    override fun close() {
        textureView?.let {
            it.texture.close()
            it.close()
        }
        textureView = null
        renderer?.close()
        renderer = null
    }
}
