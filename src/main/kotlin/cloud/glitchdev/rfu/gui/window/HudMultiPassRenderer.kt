package cloud.glitchdev.rfu.gui.window

import gg.essential.elementa.renderer.ElementaRenderState
import gg.essential.elementa.renderer.ElementaRenderer
import gg.essential.universal.UGraphics
import gg.essential.universal.UScreen
import gg.essential.universal.render.UGpuFormat
import gg.essential.universal.render.UGpuTexture
import gg.essential.universal.render.UGpuTextureView

class HudMultiPassRenderer : UScreen.Renderer {
    private val elementaRenderer = ElementaRenderer()
    private var lastWidth = 0
    private var lastHeight = 0
    private var hudTexture: UGpuTextureView? = null
    private var inventoryTexture: UGpuTextureView? = null
    private val overlayTextures = mutableListOf<UGpuTextureView>()
    private var overlayIndex = 0

    fun onFrameStart() {
        overlayIndex = 0
    }

    fun hasCachedHudTexture(): Boolean = hudTexture != null

    fun hasCachedInventoryTexture(): Boolean = inventoryTexture != null

    private fun ensureSize(width: Int, height: Int) {
        if (lastWidth == width && lastHeight == height) return
        lastWidth = width
        lastHeight = height
        hudTexture?.let {
            it.texture.close()
            it.close()
        }
        hudTexture = null
        inventoryTexture?.let {
            it.texture.close()
            it.close()
        }
        inventoryTexture = null
        for (tv in overlayTextures) {
            tv.texture.close()
            tv.close()
        }
        overlayTextures.clear()
        overlayIndex = 0
    }

    private fun createTextureView(width: Int, height: Int): UGpuTextureView {
        val device = UGraphics.getDevice()
        val texture = device.createTexture(
            null,
            UGpuTexture.Usage.TEXTURE_BINDING + UGpuTexture.Usage.RENDER_ATTACHMENT,
            UGpuFormat.DEFAULT_RGBA,
            width,
            height,
            1,
        )
        return device.createTextureView(texture, 0, 1)
    }

    private fun renderCachedPass(
        renderState: ElementaRenderState?,
        getTexture: () -> UGpuTextureView?,
        storeTexture: (UGpuTextureView) -> Unit,
        missingMessage: String,
    ): UGpuTextureView {
        if (renderState == null) return checkNotNull(getTexture()) { missingMessage }
        val width = if (renderState.screenWidth > 0) renderState.screenWidth else 1
        val height = if (renderState.screenHeight > 0) renderState.screenHeight else 1
        ensureSize(width, height)

        val textureView = getTexture() ?: createTextureView(width, height).also(storeTexture)
        elementaRenderer.renderToTexture(
            textureView,
            0, 0,
            0, 0,
            width, height,
            renderState,
        )
        return textureView
    }

    override fun render(state: UScreen.RenderState): UGpuTextureView {
        state as HudMultiPassRenderState

        if (state.pass == HudWindow.RenderPass.HUD) {
            return renderCachedPass(state.renderState, { hudTexture }, { hudTexture = it }, "Cached HUD texture missing")
        }

        if (state.pass == HudWindow.RenderPass.INVENTORY) {
            return renderCachedPass(state.renderState, { inventoryTexture }, { inventoryTexture = it }, "Cached inventory HUD texture missing")
        }

        val renderState = checkNotNull(state.renderState) { "Non-HUD pass requires an ElementaRenderState" }
        val width = if (renderState.screenWidth > 0) renderState.screenWidth else 1
        val height = if (renderState.screenHeight > 0) renderState.screenHeight else 1
        ensureSize(width, height)

        val textureView = if (overlayIndex < overlayTextures.size) {
            overlayTextures[overlayIndex]
        } else {
            createTextureView(width, height).also { overlayTextures.add(it) }
        }
        overlayIndex++

        elementaRenderer.renderToTexture(
            textureView,
            0, 0,
            0, 0,
            width, height,
            renderState,
        )

        return textureView
    }

    override fun close() {
        hudTexture?.let {
            it.texture.close()
            it.close()
        }
        hudTexture = null
        inventoryTexture?.let {
            it.texture.close()
            it.close()
        }
        inventoryTexture = null
        for (tv in overlayTextures) {
            tv.texture.close()
            tv.close()
        }
        overlayTextures.clear()
        elementaRenderer.close()
    }
}
