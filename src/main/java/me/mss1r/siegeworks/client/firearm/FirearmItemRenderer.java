package me.mss1r.siegeworks.client.firearm;

import com.mojang.blaze3d.vertex.PoseStack;
import me.mss1r.siegeworks.item.FirearmItem;
import me.mss1r.siegeworks.item.PowderFlaskItem;
import me.mss1r.siegeworks.gameplay.firearm.FirearmStack;
import me.mss1r.siegeworks.registry.SiegeworksItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

public final class FirearmItemRenderer extends BlockEntityWithoutLevelRenderer {
    private final FlaskCord mainCord = new FlaskCord();
    private final FlaskCord offCord = new FlaskCord();

    public FirearmItemRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
    }

    @Override public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack pose,
                                        MultiBufferSource buffers, int light, int overlay) {
        if (stack.getItem() instanceof PowderFlaskItem) {
            pose.pushPose();
            pose.translate(.5, .5, .5);
            var player = Minecraft.getInstance().player;
            var parts = FirearmAnimation.INSTANCE.flaskIcon(player, stack);
            boolean hand = switch (context) {
                case FIRST_PERSON_LEFT_HAND, FIRST_PERSON_RIGHT_HAND, THIRD_PERSON_LEFT_HAND, THIRD_PERSON_RIGHT_HAND -> true;
                default -> false;
            };
            if (hand && player != null && (player.getMainHandItem() == stack || player.getOffhandItem() == stack)) {
                var cord = player.getMainHandItem() == stack ? mainCord : offCord;
                var space = FirearmAnimation.flaskSpace(pose);
                parts = cord.held(PowderFlaskItem.isOpen(stack), player.tickCount + FirearmClient.partialTick(),
                        space.basis(), space.anchor());
            }
            FirearmMesh.INSTANCE.render(FirearmMesh.flaskModel(stack), pose, buffers, light, overlay,
                    part -> true, parts);
            pose.popPose();
            return;
        }
        if (stack.is(SiegeworksItems.FIREARM_RAMROD.get())) {
            pose.pushPose();
            pose.translate(.5, .5, .5);
            pose.mulPose(new org.joml.Quaternionf().rotationX(-(float) Math.PI / 2));
            pose.translate(0, 0, -11.9F / 16);
            FirearmMesh.INSTANCE.renderRamrod(pose, buffers, light, overlay);
            pose.popPose();
            return;
        }
        if (stack.is(SiegeworksItems.WHEELLOCK_SPANNER.get())) {
            pose.pushPose();
            pose.translate(.5, .5, .5);
            // The same mesh and UVs are used in the WIND clip. Centre the T in item space.
            pose.mulPose(new org.joml.Quaternionf().rotationXYZ(0, (float) Math.PI / 2, (float) Math.PI / 2));
            pose.translate(-2.7175F / 16, -.645F / 16, 7.2F / 16);
            FirearmMesh.INSTANCE.render("arquebus", pose, buffers, light, overlay, "winding_key"::equals);
            pose.popPose();
            return;
        }
        if (!(stack.getItem() instanceof FirearmItem item)) return;
        boolean stored = item.wheellock() && FirearmStack.hasRod(stack);
        pose.pushPose();
        pose.translate(.5, .5, .5);
        if (context == ItemDisplayContext.GUI) {
            FirearmMesh.INSTANCE.renderIcon(item.profile().getPath(),pose,buffers,light,overlay,stored);
            pose.popPose();
            return;
        }
        // ItemRenderer already applied the resource-pack display transform.
        // Dropped meshes use their bottom centre, independent of authored weapon pivots.
        if (context == ItemDisplayContext.GROUND) FirearmMesh.INSTANCE.alignGround(item.profile().getPath(), pose);
        FirearmMesh.INSTANCE.render(item.profile().getPath(), pose, buffers, light, overlay, part -> FirearmMesh.visibleAtRest(part, stored));
        pose.popPose();
    }
}
