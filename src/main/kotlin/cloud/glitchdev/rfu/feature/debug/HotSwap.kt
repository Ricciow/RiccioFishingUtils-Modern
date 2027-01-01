package cloud.glitchdev.rfu.feature.debug

import cloud.glitchdev.rfu.constants.text.TextColor
import cloud.glitchdev.rfu.events.EventScopes
import cloud.glitchdev.rfu.gui.window.BaseWindow
import cloud.glitchdev.rfu.utils.Chat
import cloud.glitchdev.rfu.utils.TextUtils
import cloud.glitchdev.rfu.utils.rendering.meshes.CylinderMesh
import cloud.glitchdev.rfu.utils.rendering.meshes.SphereMesh
import cloud.glitchdev.rfu.utils.rendering.meshes.Text3DLayout
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import org.slf4j.LoggerFactory
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.measureTime

internal object HotSwap {
    private const val CHANGE = "rfu.hotswap.lastChange"
    private const val LAST_COUNT = "rfu.hotswap.lastCount"
    private const val LAST_WARNING = "rfu.hotswap.lastWarning"
    private const val LAST_WARNING_TIME = "rfu.hotswap.lastWarningTime"
    private const val LAST_ERROR = "rfu.hotswap.lastError"
    private const val LAST_ERROR_TIME = "rfu.hotswap.lastErrorTime"
    private val quietPeriod = 250.milliseconds.inWholeNanoseconds

    fun install() {
        var handled = System.getProperty(CHANGE) ?: return
        var handledWarning = System.getProperty(LAST_WARNING_TIME) ?: ""
        var handledError = System.getProperty(LAST_ERROR_TIME) ?: ""
        val logger = LoggerFactory.getLogger("rfu/HotSwap")
        logger.info("HotSwap enabled. RFU listeners will restart after class changes.")
        ClientTickEvents.END_CLIENT_TICK.register { client ->
            val warningTime = System.getProperty(LAST_WARNING_TIME)
            if (warningTime != null && warningTime != handledWarning) {
                handledWarning = warningTime
                val warning = System.getProperty(LAST_WARNING)
                if (!warning.isNullOrBlank()) {
                    val text = "HotSwap: $warning"
                    if (client.player != null) {
                        Chat.sendMessage(TextUtils.debugLiteral(text, TextColor.YELLOW))
                    } else {
                        logger.warn(text)
                    }
                }
            }

            val errorTime = System.getProperty(LAST_ERROR_TIME)
            if (errorTime != null && errorTime != handledError) {
                handledError = errorTime
                val error = System.getProperty(LAST_ERROR)
                if (!error.isNullOrBlank()) {
                    val text = "HotSwap failed ($error). Restart the client if changes are incompatible."
                    if (client.player != null) {
                        Chat.sendMessage(TextUtils.debugLiteral(text, TextColor.LIGHT_RED))
                    } else {
                        logger.error(text)
                    }
                }
            }

            val change = System.getProperty(CHANGE) ?: return@register
            if (change == handled || System.nanoTime() - change.toLong() < quietPeriod) return@register
            handled = change
            if (EventScopes.isStopped) return@register

            val reloadedCount = System.clearProperty(LAST_COUNT)?.toIntOrNull()

            try {
                val elapsed = measureTime {
                    CylinderMesh.clearCache()
                    SphereMesh.clearCache()
                    Text3DLayout.clearCache()
                    EventScopes.restart()
                    (client.gui.screen() as? BaseWindow)?.onOpenWindow()
                }
                val message = if (reloadedCount != null && reloadedCount > 0) {
                    val unit = if (reloadedCount == 1) "class" else "classes"
                    "HotSwap reloaded $reloadedCount $unit and restarted RFU listeners in ${elapsed.inWholeMilliseconds} ms."
                } else {
                    "HotSwap restarted RFU listeners in ${elapsed.inWholeMilliseconds} ms."
                }
                if (client.player != null) {
                    Chat.sendMessage(TextUtils.debugLiteral(message, TextColor.LIGHT_GREEN))
                } else {
                    logger.info(message)
                }
            } catch (failure: Exception) {
                logger.error("Failed to refresh RFU after HotSwap", failure)
                if (client.player != null) {
                    Chat.sendMessage(TextUtils.debugLiteral("Failed to refresh RFU after HotSwap. Check the log.", TextColor.LIGHT_RED))
                }
            } catch (failure: LinkageError) {
                logger.error("Incompatible HotSwap changes. Restart the client.", failure)
                if (client.player != null) {
                    Chat.sendMessage(TextUtils.debugLiteral("Incompatible HotSwap changes. Restart the client.", TextColor.LIGHT_RED))
                }
            }
        }
    }
}
