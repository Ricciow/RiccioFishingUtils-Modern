package cloud.glitchdev.rfu.gui.components.elementa

import net.minecraft.client.gui.GuiGraphicsExtractor
import java.util.ArrayDeque

object VanillaOverlayRenderer {
    private class Frame(
        val owner: Any,
        val draws: MutableList<(GuiGraphicsExtractor, Int, Int) -> Unit> = mutableListOf(),
    )

    private val frames = ThreadLocal.withInitial { ArrayDeque<Frame>() }

    fun beginFrame(owner: Any) {
        val stack = frames.get()
        val iterator = stack.iterator()
        while (iterator.hasNext()) {
            if (iterator.next().owner === owner) {
                iterator.remove()
            }
        }
        stack.push(Frame(owner))
    }

    fun submit(draw: (context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) -> Unit) {
        frames.get().peek()?.draws?.add(draw)
    }

    fun flush(owner: Any, context: GuiGraphicsExtractor, mouseX: Int, mouseY: Int) {
        val stack = frames.get()
        val iterator = stack.iterator()
        var target: Frame? = null
        while (iterator.hasNext()) {
            val frame = iterator.next()
            if (frame.owner === owner) {
                iterator.remove()
                target = frame
                break
            }
        }
        val draws = target?.draws ?: return
        if (draws.isEmpty()) return

        context.nextStratum()
        for (draw in draws) {
            draw(context, mouseX, mouseY)
        }
    }
}