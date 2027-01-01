package cloud.glitchdev.rfu.feature.cosmetics

internal class AnimatedRenderEntry<T> private constructor(
    val token: Any,
    val sourceKey: Any?,
    @Volatile var sourceRef: Any?,
    @Volatile var rendered: T,
    @Volatile private var frameBucket: Long,
    private val renderAt: ((Long) -> T)?
) {
    fun getOrRender(): T {
        val renderer = renderAt ?: return rendered
        val nowMs = System.currentTimeMillis()
        val bucket = nowMs / ANIMATION_FRAME_MS
        if (frameBucket == bucket) return rendered
        val updated = renderer(nowMs)
        rendered = updated
        frameBucket = bucket
        return updated
    }

    companion object {
        private const val ANIMATION_FRAME_MS = 33L

        fun <T> static(token: Any, value: T, sourceKey: Any? = null, sourceRef: Any? = null): AnimatedRenderEntry<T> =
            AnimatedRenderEntry(token = token, sourceKey = sourceKey, sourceRef = sourceRef, rendered = value, frameBucket = 0L, renderAt = null)

        fun <T> animated(
            token: Any,
            sourceKey: Any? = null,
            sourceRef: Any? = null,
            renderAt: (Long) -> T
        ): AnimatedRenderEntry<T> {
            val nowMs = System.currentTimeMillis()
            return AnimatedRenderEntry(
                token = token,
                sourceKey = sourceKey,
                sourceRef = sourceRef,
                rendered = renderAt(nowMs),
                frameBucket = nowMs / ANIMATION_FRAME_MS,
                renderAt = renderAt
            )
        }
    }
}
