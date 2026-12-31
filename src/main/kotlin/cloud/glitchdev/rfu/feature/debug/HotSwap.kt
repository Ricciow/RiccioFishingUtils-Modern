package cloud.glitchdev.rfu.feature.debug

import cloud.glitchdev.rfu.events.EventScopes
import cloud.glitchdev.rfu.gui.window.BaseWindow
import cloud.glitchdev.rfu.utils.rendering.meshes.CylinderMesh
import cloud.glitchdev.rfu.utils.rendering.meshes.SphereMesh
import cloud.glitchdev.rfu.utils.rendering.meshes.Text3DLayout
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents
import org.slf4j.LoggerFactory
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.measureTime

internal object HotSwap {
    private const val CHANGE = "rfu.hotswap.lastChange"
    private val quietPeriod = 250.milliseconds.inWholeNanoseconds

    fun install() {
        var handled = System.getProperty(CHANGE) ?: return
        val logger = LoggerFactory.getLogger("rfu/HotSwap")
        logger.info("HotSwap enabled. RFU listeners will restart after class changes.")
        ClientTickEvents.END_CLIENT_TICK.register { client ->
            val change = System.getProperty(CHANGE) ?: return@register
            if (change == handled || System.nanoTime() - change.toLong() < quietPeriod) return@register
            handled = change
            if (EventScopes.isStopped) return@register

            try {
                val elapsed = measureTime {
                    CylinderMesh.clearCache()
                    SphereMesh.clearCache()
                    Text3DLayout.clearCache()
                    EventScopes.restart()
                    (client.gui.screen() as? BaseWindow)?.onOpenWindow()
                }
                logger.info("HotSwap restarted RFU listeners in {} ms.", elapsed.inWholeMilliseconds)
            } catch (failure: Exception) {
                logger.error("Failed to refresh RFU after HotSwap", failure)
            } catch (failure: LinkageError) {
                logger.error("Incompatible HotSwap changes. Restart the client.", failure)
            }
        }
    }
}
