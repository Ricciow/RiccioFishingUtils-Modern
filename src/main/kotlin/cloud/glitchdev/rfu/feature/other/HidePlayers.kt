package cloud.glitchdev.rfu.feature.other

import cloud.glitchdev.rfu.access.PlayerVisibilityRenderStateAccess
import cloud.glitchdev.rfu.config.categories.OtherSettings
import cloud.glitchdev.rfu.constants.ui.VisiblePlayerEquipment
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.render.registerPlayerRenderStateEvent
import cloud.glitchdev.rfu.feature.Feature
import cloud.glitchdev.rfu.feature.RFUFeature
import cloud.glitchdev.rfu.feature.fishing.FishingSession
import cloud.glitchdev.rfu.utils.World
import net.minecraft.client.Minecraft
import net.minecraft.client.renderer.entity.layers.CustomHeadLayer
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer
import net.minecraft.client.renderer.entity.layers.PlayerItemInHandLayer
import net.minecraft.client.renderer.entity.layers.RenderLayer
import net.minecraft.client.renderer.entity.layers.WingsLayer
import net.minecraft.client.renderer.entity.state.AvatarRenderState
import net.minecraft.client.renderer.entity.state.EntityRenderState
import net.minecraft.world.entity.Avatar
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.ItemStack
import java.util.EnumSet

@RFUFeature
object HidePlayers : Feature {
    private var nearbyVisibleEquipment: Set<VisiblePlayerEquipment> = emptySet()
    private var globalVisibleEquipment: Set<VisiblePlayerEquipment> = emptySet()

    override fun onInitialize(scope: EventScope) {
        updateNearbyVisibleEquipment(OtherSettings.visiblePlayerEquipment)
        updateGlobalVisibleEquipment(OtherSettings.globallyVisiblePlayerEquipment)
        scope.registerPlayerRenderStateEvent { player, state -> prepareRenderState(player, state) }
    }

    fun updateNearbyVisibleEquipment(array: Array<out VisiblePlayerEquipment>) {
        nearbyVisibleEquipment = toEquipmentSet(array)
    }

    fun updateGlobalVisibleEquipment(array: Array<out VisiblePlayerEquipment>) {
        globalVisibleEquipment = toEquipmentSet(array)
    }

    private fun toEquipmentSet(array: Array<out VisiblePlayerEquipment>): Set<VisiblePlayerEquipment> =
        if (array.isEmpty()) emptySet() else array.toCollection(EnumSet.noneOf(VisiblePlayerEquipment::class.java))

    private fun prepareRenderState(player: Avatar, state: AvatarRenderState) {
        val visible = getVisibleEquipment(player)
        (state as PlayerVisibilityRenderStateAccess).`rfu$setVisiblePlayerEquipment`(visible)
        if (visible == null) return

        if (VisiblePlayerEquipment.NAME_TAG !in visible) {
            state.nameTag = null
            state.scoreText = null
        }
        if (VisiblePlayerEquipment.PLAYER_MODEL !in visible) {
            state.displayFireAnimation = false
            state.shadowPieces.clear()
        }

        if (VisiblePlayerEquipment.HELMET !in visible) {
            state.headEquipment = ItemStack.EMPTY
            state.headItem.clear()
            state.wornHeadType = null
        }
        if (VisiblePlayerEquipment.CHESTPLATE !in visible) state.chestEquipment = ItemStack.EMPTY
        if (VisiblePlayerEquipment.LEGGINGS !in visible) state.legsEquipment = ItemStack.EMPTY
        if (VisiblePlayerEquipment.BOOTS !in visible) state.feetEquipment = ItemStack.EMPTY
    }

    private fun getVisibleEquipment(player: Avatar): Set<VisiblePlayerEquipment>? {
        val hideNearby = OtherSettings.hideNearbyPlayers
        val hideGlobal = OtherSettings.hidePlayersGlobally
        if (!hideNearby && !hideGlobal) return null

        val localPlayer = Minecraft.getInstance().player
        if (!World.isInSkyblock || localPlayer == null || player !is Player) return null

        if (hideNearby && player !== localPlayer) {
            val isFishing = FishingSession.isFishing && !FishingSession.isPaused
            if (!OtherSettings.hideNearbyPlayersOnlyWhenFishing || isFishing) {
                val radius = OtherSettings.hideNearbyPlayersRadius.toDouble()
                if (localPlayer.distanceToSqr(player) <= radius * radius &&
                    player.displayName.string.startsWith("§8[")
                ) {
                    return nearbyVisibleEquipment
                }
            }
        }

        if (hideGlobal) {
            return globalVisibleEquipment
        }
        return null
    }

    private fun getVisibleEquipment(state: EntityRenderState): Set<VisiblePlayerEquipment>? =
        (state as? PlayerVisibilityRenderStateAccess)?.`rfu$visiblePlayerEquipment`()

    fun shouldRenderModel(state: EntityRenderState): Boolean {
        val visible = getVisibleEquipment(state) ?: return true
        return VisiblePlayerEquipment.PLAYER_MODEL in visible
    }

    fun shouldRenderLayer(state: EntityRenderState, layer: RenderLayer<*, *>): Boolean {
        val visible = getVisibleEquipment(state) ?: return true
        return when (layer) {
            is HumanoidArmorLayer<*, *, *> -> true
            is CustomHeadLayer<*, *> -> VisiblePlayerEquipment.HELMET in visible
            is WingsLayer<*, *> -> VisiblePlayerEquipment.CHESTPLATE in visible
            is PlayerItemInHandLayer<*, *> -> VisiblePlayerEquipment.HELD_ITEMS in visible
            else -> VisiblePlayerEquipment.PLAYER_MODEL in visible
        }
    }
}
