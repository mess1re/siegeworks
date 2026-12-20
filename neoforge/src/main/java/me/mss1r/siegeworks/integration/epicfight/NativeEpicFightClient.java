package me.mss1r.siegeworks.integration.epicfight;

import me.mss1r.siegeworks.client.firearm.FirearmClient;
import me.mss1r.siegeworks.client.firearm.FirearmAnimation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.layers.PlayerItemInHandLayer;
import net.minecraft.world.entity.EntityType;
import net.neoforged.bus.api.IEventBus;
import yesman.epicfight.api.client.event.EpicFightClientEventHooks;
import yesman.epicfight.api.event.EpicFightEventHooks;
import yesman.epicfight.gameasset.Animations;
import yesman.epicfight.client.events.engine.RenderEngine;
import yesman.epicfight.client.renderer.patched.entity.PatchedLivingEntityRenderer;

final class NativeEpicFightClient {
    private NativeEpicFightClient() {}
    @SuppressWarnings({"rawtypes", "unchecked"})
    static void register(IEventBus bus) {
        EpicFightClientEventHooks.Render.VALIDATE_PLAYER_MODEL_TO_RENDER.registerEvent(event -> {
            if (EpicSiegePlayerModel.shouldUseVanillaRenderer(event.getPlayerPatch().getOriginal(),
                    Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false))) {
                event.setShouldRender(false);
            }
        }, "siegeworks:crew_model");
        EpicFightClientEventHooks.Render.PREPARE_MODEL_TO_RENDER.registerEvent(event ->
                EpicLadderCarryPose.apply(event.getEntityPatch(), event.getPartialTicks()), "siegeworks:ladder_carry");
        EpicFightClientEventHooks.Registry.MODIFY_PATCHED_ENTITY.registerEvent(event -> {
            var engine = RenderEngine.getInstance();
            if (event.get(EntityType.PLAYER) instanceof PatchedLivingEntityRenderer renderer) {
                renderer.addPatchedLayerAlways(PlayerItemInHandLayer.class, new EpicFirearmLayer<>(engine::getItemRenderer));
            }
            engine.getFirstPersonRenderer().addPatchedLayerAlways(PlayerItemInHandLayer.class,
                    new EpicFirearmLayer<>(engine::getItemRenderer));
        }, "siegeworks:firearm_layer");
        // EF 21 plays an extra one-handed equip gesture on every slot swap.
        // Our two-handed poses already animate the tool arriving in that hand.
        EpicFightEventHooks.Animation.BEGIN.registerEvent(event -> {
            var animation = event.getAnimation();
            if (animation != Animations.BIPED_EQUIP_ITEM && animation != Animations.BIPED_EQUIP_ITEM_OFFHAND
                    && animation != Animations.BIPED_UNEQUIP_ITEM_OFFHAND) return;
            var patch = event.getEntityPatch();
            var player = patch.getOriginal();
            if (!player.level().isClientSide || !FirearmAnimation.holds(player)) return;
            if (animation != Animations.BIPED_EQUIP_ITEM && EpicFirearmAnimations.activeAction(player).isEmpty()
                    && !EpicFirearmPlayback.lowering(player)) return;
            patch.getClientAnimator().getCompositeLayer(animation.get().getPriority()).disableLayer();
        }, "siegeworks:firearm_grip");
        EpicFightClientEventHooks.Camera.COUPLE_CAMERA.registerEvent(event -> {
            var player = Minecraft.getInstance().player;
            if (player != null && FirearmClient.aiming(player)) event.setShouldCouple(true);
        }, "siegeworks:firearm_camera");
    }
}
