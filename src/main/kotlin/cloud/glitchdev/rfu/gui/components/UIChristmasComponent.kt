package cloud.glitchdev.rfu.gui.components

import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.gui.components.elementa.SnowPositionConstraint
import cloud.glitchdev.rfu.utils.SeasonalEffects
import cloud.glitchdev.rfu.utils.gui.setHidden
import gg.essential.elementa.components.UIContainer
import gg.essential.elementa.components.UIImage
import gg.essential.elementa.constraints.AspectConstraint
import gg.essential.elementa.constraints.CenterConstraint
import gg.essential.elementa.dsl.childOf
import gg.essential.elementa.dsl.constrain
import gg.essential.elementa.dsl.effect
import gg.essential.elementa.dsl.minus
import gg.essential.elementa.dsl.percent
import gg.essential.elementa.dsl.pixels
import gg.essential.elementa.dsl.toConstraint
import gg.essential.elementa.effects.ScissorEffect
import net.minecraft.resources.Identifier
import java.awt.Color
import java.awt.image.BufferedImage
import java.util.concurrent.CompletableFuture
import javax.imageio.ImageIO

class UIChristmasComponent : UIContainer() {
    companion object {
        private const val SNOW_RESOURCE_PATH = "/assets/minecraft/textures/environment/snow.png"
        private val SNOW_IDENTIFIER = Identifier.withDefaultNamespace("textures/environment/snow.png")

        @Volatile
        private var cachedBaseSnow: BufferedImage? = null

        private fun loadBaseSnowImage(): BufferedImage {
            cachedBaseSnow?.let { return it }
            val fromResourceManager = runCatching {
                mc.resourceManager.open(SNOW_IDENTIFIER).use { ImageIO.read(it) }
            }.getOrNull()
            val loaded = fromResourceManager
                ?: UIChristmasComponent::class.java.getResourceAsStream(SNOW_RESOURCE_PATH)?.use { ImageIO.read(it) }
                ?: BufferedImage(64, 256, BufferedImage.TYPE_INT_ARGB)
            cachedBaseSnow = loaded
            return loaded
        }

        private fun buildTiledSnowSheet(
            columns: Int,
            verticalCopies: Int,
            phaseSeed: Int
        ): CompletableFuture<BufferedImage> = CompletableFuture.supplyAsync {
            val base = loadBaseSnowImage()
            val w = base.width.coerceAtLeast(1)
            val h = base.height.coerceAtLeast(1)
            val sheet = BufferedImage(w * columns, h * verticalCopies, BufferedImage.TYPE_INT_ARGB)
            val g = sheet.createGraphics()
            try {
                for (col in 0 until columns) {
                    val destX = col * w
                    val offsetY = ((col * 73 + phaseSeed * 37) % 100) * h / 100
                    for (row in 0 until verticalCopies) {
                        val destY = row * h
                        g.drawImage(
                            base,
                            destX, destY + offsetY, destX + w, destY + h,
                            0, 0, w, h - offsetY,
                            null
                        )
                        if (offsetY > 0) {
                            g.drawImage(
                                base,
                                destX, destY, destX + w, destY + offsetY,
                                0, h - offsetY, w, h,
                                null
                            )
                        }
                    }
                }
            } finally {
                g.dispose()
            }
            sheet
        }
    }

    init {
        constrain {
            x = CenterConstraint()
            y = CenterConstraint()
            width = 100.percent - 4.pixels
            height = 100.percent - 4.pixels
        }
        effect(ScissorEffect())

        addSnowLayer(
            columns = 6,
            verticalCopies = 3,
            phaseSeed = 1,
            fallDurationSeconds = 16.0,
            swayFraction = 0.03f,
            swayPeriodSeconds = 26.0,
            phaseOffsetSeconds = 4.2,
            tint = Color(220, 238, 255, 48)
        )

        addSnowLayer(
            columns = 4,
            verticalCopies = 2,
            phaseSeed = 3,
            fallDurationSeconds = 9.5,
            swayFraction = 0.05f,
            swayPeriodSeconds = 20.0,
            phaseOffsetSeconds = 0.0,
            tint = Color(255, 255, 255, 85)
        )
    }

    private fun addSnowLayer(
        columns: Int,
        verticalCopies: Int,
        phaseSeed: Int,
        fallDurationSeconds: Double,
        swayFraction: Float,
        swayPeriodSeconds: Double,
        phaseOffsetSeconds: Double,
        tint: Color
    ) {
        val widthMultiplier = 1f + (swayFraction * 2f) + 0.02f
        val aspectRatio = (4f * verticalCopies) / columns.toFloat()

        UIImage(buildTiledSnowSheet(columns, verticalCopies, phaseSeed)).apply {
            textureMinFilter = UIImage.TextureScalingMode.NEAREST
            textureMagFilter = UIImage.TextureScalingMode.NEAREST
        }.constrain {
            x = SnowPositionConstraint(
                isX = true,
                fallDurationSeconds = fallDurationSeconds,
                verticalCopies = verticalCopies,
                swayFraction = swayFraction,
                swayPeriodSeconds = swayPeriodSeconds,
                phaseOffsetSeconds = phaseOffsetSeconds
            )
            y = SnowPositionConstraint(
                isX = false,
                fallDurationSeconds = fallDurationSeconds,
                verticalCopies = verticalCopies,
                swayFraction = swayFraction,
                swayPeriodSeconds = swayPeriodSeconds,
                phaseOffsetSeconds = phaseOffsetSeconds
            )
            width = (widthMultiplier * 100f).percent
            height = AspectConstraint(aspectRatio)
            color = tint.toConstraint()
        } childOf this
    }

    override fun isPointInside(x: Float, y: Float): Boolean = false

    fun update() {
        setHidden(!SeasonalEffects.christmasActive)
    }
}
