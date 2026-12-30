package cloud.glitchdev.rfu.gui.window

import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.config.RFUSettings
import cloud.glitchdev.rfu.constants.text.TextColor
import cloud.glitchdev.rfu.constants.text.TextStyle
import cloud.glitchdev.rfu.events.keybind.KeyContext
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.connection.registerJoinEvent
import cloud.glitchdev.rfu.events.managers.render.registerHudRenderEvent
import cloud.glitchdev.rfu.events.managers.input.registerKeybind
import cloud.glitchdev.rfu.events.managers.lifecycle.registerShutdownEvent
import cloud.glitchdev.rfu.events.managers.lifecycle.registerTickEvent
import cloud.glitchdev.rfu.gui.UIScheme
import cloud.glitchdev.rfu.gui.components.UIButton
import cloud.glitchdev.rfu.gui.components.hud.UIFakeInventory
import cloud.glitchdev.rfu.gui.hud.AbstractHudElement
import cloud.glitchdev.rfu.data.hud.DefaultHudManager
import cloud.glitchdev.rfu.data.hud.HudManager
import cloud.glitchdev.rfu.utils.Chat
import cloud.glitchdev.rfu.utils.TextUtils
import cloud.glitchdev.rfu.utils.gui.Gui
import cloud.glitchdev.rfu.utils.gui.isHidden
import cloud.glitchdev.rfu.utils.gui.setHidden
import gg.essential.elementa.components.UIBlock
import gg.essential.elementa.components.UIContainer
import gg.essential.elementa.components.UIWrappedText
import gg.essential.elementa.constraints.CenterConstraint
import gg.essential.elementa.constraints.ChildBasedSizeConstraint
import gg.essential.elementa.constraints.RelativeWindowConstraint
import gg.essential.elementa.constraints.SiblingConstraint
import gg.essential.elementa.dsl.childOf
import gg.essential.elementa.dsl.constrain
import gg.essential.elementa.dsl.minus
import gg.essential.elementa.dsl.percent
import gg.essential.elementa.dsl.pixels
import gg.essential.elementa.dsl.toConstraint
import cloud.glitchdev.rfu.config.categories.OtherSettings
import cloud.glitchdev.rfu.data.other.EmojiPreferences
import gg.essential.universal.UResolution
import net.minecraft.client.gui.GuiGraphicsExtractor
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen
import java.awt.Color

object HudWindow : BaseWindow(false) {
    val backgroundColor = UIScheme.darkBackground.toConstraint()
    lateinit var background : UIBlock
    var isEditingOpen = false
    var isExportMode = false
    val hudElements : MutableList<AbstractHudElement> = mutableListOf()

    var currentContainerScreen: AbstractContainerScreen<*>? = null
        private set

    val isOnInventory: Boolean
        get() = if (isEditingOpen) currentEditTarget == EditTarget.INVENTORY else currentContainerScreen != null

    var isInteractingWithHud: Boolean = false
        private set

    lateinit var snapLinesContainer: UIContainer
    lateinit var vSnapLine: UIContainer
    lateinit var hSnapLine: UIContainer
    lateinit var infoText : UIWrappedText
    lateinit var exportBanner : UIWrappedText
    lateinit var bottomControls : UIContainer
    lateinit var modeToggleButton : UIButton
    lateinit var resetButton : UIButton
    lateinit var fakeInventory : UIFakeInventory

    private var resetClickTimestamp = 0L
    private var isConfirmingReset = false
    private var hudLoaded = false

    enum class RenderPass {
        NONE,
        HUD,
        INVENTORY
    }

    enum class EditTarget {
        HUD,
        INVENTORY
    }

    var currentEditTarget: EditTarget = EditTarget.HUD
        private set

    var currentRenderPass: RenderPass = RenderPass.NONE
        private set

    private const val HUD_CACHE_SAFETY_REFRESH_MS = 1000L

    private class PassCacheState {
        @Volatile
        var dirty = true
        var lastRenderMs = 0L
        var lastWidth = 0
        var lastHeight = 0
        var lastScaleFactor = 0.0
        var lastEmojisEnabled = false
        var lastEmojiVersion = -1L
        var lastTextBleed = false
        var lastSkyOceanPatch = false

        fun canReuse(hasTexture: Boolean): Boolean {
            if (dirty || !hasTexture) return false
            if (UResolution.windowWidth != lastWidth || UResolution.windowHeight != lastHeight) return false
            if (UResolution.scaleFactor != lastScaleFactor) return false
            if (OtherSettings.emojis != lastEmojisEnabled) return false
            if (EmojiPreferences.disabledVersion != lastEmojiVersion) return false
            if (OtherSettings.patchElementaTextBleed != lastTextBleed) return false
            if (OtherSettings.patchSkyOceanTextWidth != lastSkyOceanPatch) return false
            if (System.currentTimeMillis() - lastRenderMs >= HUD_CACHE_SAFETY_REFRESH_MS) return false
            return true
        }

        fun recordRendered() {
            dirty = false
            lastRenderMs = System.currentTimeMillis()
            lastWidth = UResolution.windowWidth
            lastHeight = UResolution.windowHeight
            lastScaleFactor = UResolution.scaleFactor
            lastEmojisEnabled = OtherSettings.emojis
            lastEmojiVersion = EmojiPreferences.disabledVersion
            lastTextBleed = OtherSettings.patchElementaTextBleed
            lastSkyOceanPatch = OtherSettings.patchSkyOceanTextWidth
        }
    }

    private var multiPassRenderer: HudMultiPassRenderer? = null
    private val hudCache = PassCacheState()
    private val inventoryCache = PassCacheState()
    private var wasHoveringInventoryHud = false

    fun markHudDirty() {
        hudCache.dirty = true
        inventoryCache.dirty = true
    }

    override fun uCreateRenderer(): Renderer {
        val renderer = HudMultiPassRenderer()
        multiPassRenderer = renderer
        markHudDirty()
        return renderer
    }

    override fun uExtractRenderState(mouseX: Int, mouseY: Int, partialTicks: Float): RenderState {
        val pass = currentRenderPass
        if (!isEditingOpen) {
            if (pass == RenderPass.HUD && hudCache.canReuse(multiPassRenderer?.hasCachedHudTexture() == true)) {
                return HudMultiPassRenderState(renderState = null, pass = RenderPass.HUD)
            }
            if (pass == RenderPass.INVENTORY) {
                val isHovering = isInteractingWithHud || getHoveredElement(mouseX.toDouble(), mouseY.toDouble()) != null
                if (!isHovering && !wasHoveringInventoryHud &&
                    inventoryCache.canReuse(multiPassRenderer?.hasCachedInventoryTexture() == true)
                ) {
                    return HudMultiPassRenderState(renderState = null, pass = RenderPass.INVENTORY)
                }
                window.prepareFrame()
                val extracted = window.extractRenderState()
                wasHoveringInventoryHud = isHovering
                if (!isHovering) {
                    inventoryCache.recordRendered()
                }
                return HudMultiPassRenderState(renderState = extracted, pass = RenderPass.INVENTORY)
            }
        }
        window.prepareFrame()
        val extracted = window.extractRenderState()
        if (pass == RenderPass.HUD && !isEditingOpen) {
            hudCache.recordRendered()
        }
        return HudMultiPassRenderState(renderState = extracted, pass = pass)
    }
    fun onFrameExtractionStart() {
        multiPassRenderer?.onFrameStart()
    }

    init {
        create()
    }

    internal fun initialize(scope: EventScope) {
        scope.onClose {
            val wasEditing = isEditingOpen
            hudLoaded = false
            currentContainerScreen = null
            isInteractingWithHud = false
            wasHoveringInventoryHud = false
            isExportMode = false
            stopEditing()
            val isCurrentScreen = mc.gui.screen() === this
            if (wasEditing && isCurrentScreen) {
                mc.gui.setScreen(null)
            }
        }
        hudLoaded = true
        currentContainerScreen = mc.gui.screen() as? AbstractContainerScreen<*>
        scope.registerKeybind {
            key = { RFUSettings.moveHudKeybind }
            context = KeyContext.IN_GAME
            onPress = { openEditingGui(EditTarget.HUD) }
        }

        scope.registerKeybind {
            key = { RFUSettings.moveHudKeybind }
            context = KeyContext.CONTAINER_ONLY
            consume = true
            onPress = { openEditingGui(EditTarget.INVENTORY) }
        }

        scope.registerHudRenderEvent { context, ticks ->
            if (!isEditingOpen) {
                currentRenderPass = RenderPass.HUD
                try {
                    //~ if >=26.4 'extractRenderState(context, 0, 0, ticks)' -> 'context.extractWithoutMouse { extractRenderState(context) }' {
                    context.extractWithoutMouse { extractRenderState(context) }
                    //~}
                } finally {
                    currentRenderPass = RenderPass.NONE
                }
            }
        }

        scope.registerShutdownEvent(0) {
            if (window.getWidth() > 0f && window.getHeight() > 0f) {
                HudManager.saveResolution(window.getWidth(), window.getHeight())
            }
            for(element in hudElements) {
                HudManager.updateElementConfig(element)
            }
        }

        scope.registerTickEvent {
            if (isConfirmingReset && System.currentTimeMillis() - resetClickTimestamp > 10000L) {
                revertResetButton()
            }
        }

        scope.registerJoinEvent(delayMillis = 500L) {
            resolvePositionsOnWorldJoin()
        }
    }

    fun resolvePositionsOnWorldJoin() {
        val screenWidth = window.getWidth()
        val screenHeight = window.getHeight()
        if (screenWidth <= 0f || screenHeight <= 0f) return

        HudManager.saveResolution(screenWidth, screenHeight)

        if (!HudManager.hudData.hasInitializedDefaults) {
            if (HudManager.hudData.hudElements.isEmpty()) {
                HudManager.resetToDefaults(screenWidth, screenHeight, hudElements)
                return
            } else {
                HudManager.hudData.hasInitializedDefaults = true
                HudManager.hudFile.save()
            }
        }

        var anyResolved = false
        for (element in hudElements) {
            if (!HudManager.hasElementConfig(element.id)) {
                val calculated = DefaultHudManager.calculateDefaultPosition(element, screenWidth, screenHeight)
                element.currentX = calculated.x
                element.currentY = calculated.y
                element.scale = calculated.scale
                HudManager.hudData.update(element.id, calculated.x, calculated.y, calculated.scale)
                element.updateState()
                anyResolved = true
            }
        }
        if (anyResolved) {
            HudManager.hudFile.save()
        }
    }

    fun onInventoryOpened(screen: AbstractContainerScreen<*>) {
        if (!hudLoaded) return
        currentContainerScreen = screen
        isInteractingWithHud = false
        wasHoveringInventoryHud = false
        for (element in hudElements) {
            element.updateState()
        }
        markHudDirty()
    }

    fun onInventoryClosed() {
        if (!hudLoaded) return
        currentContainerScreen = null
        isInteractingWithHud = false
        wasHoveringInventoryHud = false
        if (OtherSettings.patchElementaMemoryLeaks) {
            window.invalidateCachedConstraints()
        }
        for (element in hudElements) {
            element.updateState()
        }
        markHudDirty()
    }

    fun shouldRenderOnInventory(): Boolean {
        if (!hudLoaded || isEditingOpen) return false
        for (element in hudElements) {
            if (element.renderOnInventory && !element.isHidden() && element.isOnInventory) {
                return true
            }
        }
        return false
    }

    fun renderOnInventory(context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, deltaTicks: Float) {
        if (!shouldRenderOnInventory()) return
        currentRenderPass = RenderPass.INVENTORY
        try {
            //~ if >=26.4 'extractRenderState(context, mouseX, mouseY, deltaTicks)' -> 'extractRenderState(context)' {
            extractRenderState(context)
            //~}
        } finally {
            currentRenderPass = RenderPass.NONE
        }
    }

    fun getHoveredElement(x: Double, y: Double): AbstractHudElement? {
        val fx = x.toFloat()
        val fy = y.toFloat()
        for (element in hudElements.asReversed()) {
            if (element.enabled && element.renderOnInventory && element.isOnInventory && !element.isHidden() && element.isPointInside(fx, fy)) {
                return element
            }
        }
        return null
    }

    fun handleMouseClicked(mouseX: Double, mouseY: Double, button: Int): Boolean {
        if (isEditingOpen) return false
        val hovered = getHoveredElement(mouseX, mouseY)
        if (hovered != null && hovered.isClickableOnInventory) {
            isInteractingWithHud = true
            inventoryCache.dirty = true
            hovered.mouseClick(mouseX, mouseY, button)
            return true
        }
        return false
    }

    fun handleMouseReleased(): Boolean {
        if (isEditingOpen) return false
        val wasInteracting = isInteractingWithHud
        window.mouseRelease()
        isInteractingWithHud = false
        if (wasInteracting) {
            inventoryCache.dirty = true
        }
        return wasInteracting
    }

    fun handleMouseDragged(): Boolean {
        if (isEditingOpen) return false
        if (isInteractingWithHud) {
            return true
        }
        return false
    }

    fun handleMouseScrolled(mouseX: Double, mouseY: Double, scrollX: Double, scrollY: Double): Boolean {
        if (isEditingOpen) return false
        val hovered = getHoveredElement(mouseX, mouseY)
        if (hovered != null && hovered.isClickableOnInventory) {
            inventoryCache.dirty = true
            hovered.mouseScroll(scrollX, scrollY)
            return true
        }
        return false
    }

    fun openEditingGui(target: EditTarget = if (isOnInventory) EditTarget.INVENTORY else EditTarget.HUD) {
        openGuiInternal(target, exportMode = false)
    }

    fun openExportGui(target: EditTarget = EditTarget.HUD) {
        openGuiInternal(target, exportMode = true)
    }

    private fun openGuiInternal(target: EditTarget, exportMode: Boolean) {
        if (!hudLoaded) return
        resolvePositionsOnWorldJoin()
        isExportMode = exportMode
        isEditingOpen = true
        switchEditTarget(target)
        Gui.openGui(this)
    }

    fun getModeButtonText(): String = when (currentEditTarget) {
        EditTarget.HUD -> "Mode: HUD"
        EditTarget.INVENTORY -> "Mode: Inv"
    }

    fun switchEditTarget(target: EditTarget) {
        currentEditTarget = target
        refreshModeButton()
        if (target == EditTarget.INVENTORY && ::fakeInventory.isInitialized) {
            fakeInventory.refreshTexture()
        }
        if (isExportMode && ::exportBanner.isInitialized) {
            val targetLabel = if (target == EditTarget.HUD) "HUD elements visible" else "Inventory elements visible"
            exportBanner.setText(
                """§6HUD Layout Designer §7($targetLabel)§r
                  |§ePress §cESC§e to export to clipboard!§r""".trimMargin()
            )
        }
        for (element in hudElements) {
            val shouldEdit = when (target) {
                EditTarget.HUD -> element.renderOnHud
                EditTarget.INVENTORY -> element.renderOnInventory
            }
            if (shouldEdit) {
                element.openEdit(preview = isExportMode)
            } else {
                element.closeEdit()
            }
        }
        updateState()
    }

    fun refreshModeButton() {
        if (!::modeToggleButton.isInitialized) return
        modeToggleButton.updateText(getModeButtonText())
    }

    private fun stopEditing() {
        isEditingOpen = false
        showSnapLines(null, null)
        revertResetButton()
        updateState()
    }

    override fun onWindowClose() {
        if (!hudLoaded) return
        stopEditing()
        if (isExportMode) {
            val elementsToExport = hudElements.filter {
                when (currentEditTarget) {
                    EditTarget.HUD -> it.renderOnHud
                    EditTarget.INVENTORY -> it.renderOnInventory
                }
            }
            DefaultHudManager.exportLayoutToJson(window.getWidth(), window.getHeight(), elementsToExport)
            isExportMode = false
        }

        if (window.getWidth() > 0f && window.getHeight() > 0f) {
            HudManager.saveResolution(window.getWidth(), window.getHeight())
        }

        for (element in hudElements) {
            element.closeEdit()
            HudManager.updateElementConfig(element)
        }
        HudManager.hudFile.save()
    }

    fun updateState() {
        background.setHidden(!isEditingOpen)
        if (::exportBanner.isInitialized) exportBanner.setHidden(!isExportMode)
        if (::infoText.isInitialized) infoText.setHidden(isExportMode)
        if (::resetButton.isInitialized) resetButton.setHidden(isExportMode)
        if (::bottomControls.isInitialized) bottomControls.setHidden(!isEditingOpen)
        if (::fakeInventory.isInitialized) fakeInventory.setHidden(!isEditingOpen || currentEditTarget != EditTarget.INVENTORY)
        markHudDirty()
    }

    fun showSnapLines(x: Float?, y: Float?) {
        if (::vSnapLine.isInitialized) {
            if (x != null) {
                vSnapLine.constrain { this.x = (x - 0.5f).pixels() }
                vSnapLine.setHidden(false)
            } else {
                vSnapLine.setHidden(true)
            }
        }

        if (::hSnapLine.isInitialized) {
            if (y != null) {
                hSnapLine.constrain { this.y = (y - 0.5f).pixels() }
                hSnapLine.setHidden(false)
            } else {
                hSnapLine.setHidden(true)
            }
        }
    }

    fun setInfotextState(state : Boolean) {
        if (!isExportMode && ::infoText.isInitialized) {
            infoText.setHidden(!state)
        }
        if (::bottomControls.isInitialized) {
            bottomControls.setHidden(!state || !isEditingOpen)
        }
    }

    private fun handleResetButtonClick() {
        val now = System.currentTimeMillis()
        if (!isConfirmingReset) {
            isConfirmingReset = true
            resetClickTimestamp = now
            resetButton.updateText("Click again to confirm")
        } else {
            val elapsed = now - resetClickTimestamp
            if (elapsed < 250) {
                return
            }
            if (elapsed <= 10000L) {
                resetAllToDefaults()
                revertResetButton()
            } else {
                isConfirmingReset = true
                resetClickTimestamp = now
                resetButton.updateText("Click again to confirm")
            }
        }
    }

    fun revertResetButton() {
        isConfirmingReset = false
        resetClickTimestamp = 0L
        if (::resetButton.isInitialized) {
            resetButton.updateText("Reset HUD")
        }
    }

    fun resetAllToDefaults() {
        HudManager.resetToDefaults(window.getWidth(), window.getHeight(), hudElements)
        Chat.sendMessage(TextUtils.rfuLiteral("HUD has been reset to default positions.", TextStyle(TextColor.LIGHT_GREEN)))
    }

    fun create() {
        background = UIBlock(backgroundColor).constrain {
            x = CenterConstraint()
            y = CenterConstraint()
            width = RelativeWindowConstraint(1f)
            height = RelativeWindowConstraint(1f)
        } childOf window

        fakeInventory = UIFakeInventory() childOf background

        infoText = UIWrappedText(
            text = """Hold Ctrl/Shift to disable snapping
                     |Scroll up/down to resize, hold Ctrl/Shift for more precision
                     |Middle-click a HUD element to open its settings""".trimMargin(),
            shadow = true,
            centered = true
        ).constrain {
            x = CenterConstraint()
            y = 100.percent - 60.pixels
        } childOf background

        exportBanner = UIWrappedText(
            text = """§6HUD Layout Designer §7(All elements visible)§r
                     |§ePress §cESC§e to export to clipboard!§r""".trimMargin(),
            shadow = true,
            centered = true
        ).constrain {
            x = CenterConstraint()
            y = 20.pixels()
        } childOf background

        bottomControls = UIContainer().constrain {
            x = CenterConstraint()
            y = 100.percent() - 24.pixels()
            height = 18.pixels()
            width = ChildBasedSizeConstraint()
        } childOf background

        modeToggleButton = UIButton(getModeButtonText(), radiusProps = 4f, onClick = {
            val nextTarget = if (currentEditTarget == EditTarget.HUD) EditTarget.INVENTORY else EditTarget.HUD
            switchEditTarget(nextTarget)
        }).constrain {
            x = 0.pixels()
            y = CenterConstraint()
            width = 110.pixels()
            height = 18.pixels()
        } childOf bottomControls

        resetButton = UIButton("Reset HUD", radiusProps = 4f, onClick = {
            handleResetButtonClick()
        }).constrain {
            x = SiblingConstraint(10f)
            y = CenterConstraint()
            width = 110.pixels()
            height = 18.pixels()
        } childOf bottomControls

        refreshModeButton()

        snapLinesContainer = UIContainer().constrain {
            x = 0.pixels()
            y = 0.pixels()
            width = 0.pixels()
            height = 0.pixels()
        } childOf window

        vSnapLine = UIContainer().constrain {
            x = (-1000).pixels()
            y = 0.pixels()
            width = 1.pixels()
            height = RelativeWindowConstraint(1f)
        } childOf snapLinesContainer
        vSnapLine.isFloating = true

        hSnapLine = UIContainer().constrain {
            x = 0.pixels()
            y = (-1000).pixels()
            width = RelativeWindowConstraint(1f)
            height = 1.pixels()
        } childOf snapLinesContainer
        hSnapLine.isFloating = true

        // Create dots for lines
        repeat(100) { index ->
            val offset = index * 10f
            UIBlock(Color.WHITE).constrain {
                x = CenterConstraint()
                y = offset.pixels()
                width = 1.pixels()
                height = 5.pixels()
            } childOf vSnapLine

            UIBlock(Color.WHITE).constrain {
                x = offset.pixels()
                y = CenterConstraint()
                width = 5.pixels()
                height = 1.pixels()
            } childOf hSnapLine
        }

        vSnapLine.hide(instantly = true)
        hSnapLine.hide(instantly = true)
        background.hide()
    }

    fun registerHudElement(element: AbstractHudElement) {
        element childOf window
        hudElements.add(element)
        val existing = HudManager.getElementConfig(element)

        if (existing != null) {
            element.apply {
                currentX = existing.x
                currentY = existing.y
                scale = existing.scale
            }
        } else {
            val savedW = HudManager.hudData.screenWidth
            val savedH = HudManager.hudData.screenHeight

            if (savedW > 0f && savedH > 0f) {
                val calculated = DefaultHudManager.calculateDefaultPosition(element, savedW, savedH)
                element.currentX = calculated.x
                element.currentY = calculated.y
                element.scale = calculated.scale
                HudManager.hudData.update(element.id, calculated.x, calculated.y, calculated.scale)
                HudManager.hudFile.save()
            } else {
                element.currentX = element.defaultX
                element.currentY = element.defaultY
                element.scale = 1f
            }
        }
        markHudDirty()
    }

    internal fun unregisterHudElement(element: AbstractHudElement) {
        hudElements.remove(element)
        window.removeChild(element)
        markHudDirty()
    }
}
