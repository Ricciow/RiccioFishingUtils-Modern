package cloud.glitchdev.rfu.gui.components.elementa

import gg.essential.elementa.UIComponent
import gg.essential.elementa.constraints.ConstraintType
import gg.essential.elementa.constraints.PositionConstraint
import gg.essential.elementa.constraints.resolution.ConstraintVisitor
import kotlin.math.sin

class SnowPositionConstraint(
    private val isX: Boolean,
    private val fallDurationSeconds: Double,
    private val verticalCopies: Int,
    private val swayFraction: Float,
    private val swayPeriodSeconds: Double,
    private val phaseOffsetSeconds: Double
) : PositionConstraint {
    companion object {
        private val START_NANOS = System.nanoTime()
    }

    override var cachedValue = 0f
    override var recalculate: Boolean
        get() = true
        set(_) {}
    override var constrainTo: UIComponent? = null

    override fun getXPositionImpl(component: UIComponent): Float {
        val parent = constrainTo ?: component.parent
        val elapsed = ((System.nanoTime() - START_NANOS) / 1_000_000_000.0) + phaseOffsetSeconds
        val sway = sin(elapsed * (2.0 * Math.PI / swayPeriodSeconds)).toFloat()
        val extraWidth = (component.getWidth() - parent.getWidth()).coerceAtLeast(0f)
        val centerOffset = -extraWidth * 0.5f
        val maxSway = (extraWidth * 0.5f).coerceAtMost(parent.getWidth() * swayFraction)
        return parent.getLeft() + centerOffset + sway * maxSway
    }

    override fun getYPositionImpl(component: UIComponent): Float {
        val parent = constrainTo ?: component.parent
        val elapsed = ((System.nanoTime() - START_NANOS) / 1_000_000_000.0) + phaseOffsetSeconds
        val progress = ((elapsed % fallDurationSeconds) / fallDurationSeconds).toFloat()
        val periodHeight = component.getHeight() / verticalCopies.toFloat()
        return parent.getTop() - periodHeight + (progress * periodHeight)
    }

    override fun visitImpl(visitor: ConstraintVisitor, type: ConstraintType) {
        if (isX) {
            visitor.visitParent(ConstraintType.X)
            visitor.visitParent(ConstraintType.WIDTH)
            visitor.visitSelf(ConstraintType.WIDTH)
        } else {
            visitor.visitParent(ConstraintType.Y)
            visitor.visitSelf(ConstraintType.HEIGHT)
        }
    }
}
