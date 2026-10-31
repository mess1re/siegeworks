package me.mss1r.siegeworks.client.harness;

import com.mojang.blaze3d.vertex.PoseStack;
import me.mss1r.siegeworks.Siegeworks;
import me.mss1r.siegeworks.client.rope.RopeRenderer;
import me.mss1r.siegeworks.client.rope.SiegeRopeAnchors;
import me.mss1r.siegeworks.gameplay.towing.TowShaftFrame;
import me.mss1r.siegeworks.platform.MinecraftVersionCompat;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.model.GeoModel;

import java.util.Optional;

public final class TowShaftRenderer {
    private static final ResourceLocation SHAFT_TEXTURE =
            MinecraftVersionCompat.id(Siegeworks.MOD_ID, "textures/entity/tow_shaft.png");
    private static final ResourceLocation LASHING_TEXTURE =
            MinecraftVersionCompat.id(Siegeworks.MOD_ID, "textures/entity/rope.png");

    private static final float SHAFT_WIDTH = 1.5F / 16.0F;

    private TowShaftRenderer() {
    }

    public static void renderArticulated(PoseStack pose, MultiBufferSource buffer, GeoModel<?> model,
                                        String leftName, String rightName,
                                        me.mss1r.siegeworks.entity.base.AbstractSiegeEntity cart,
                                        LivingEntity mount, float partial, int light) {
        var left = SiegeRopeAnchors.modelPosition(model, leftName);
        var right = SiegeRopeAnchors.modelPosition(model, rightName);
        if (left.isEmpty() || right.isEmpty()) return;
        float cartYaw = net.minecraft.util.Mth.rotLerp(partial, cart.yBodyRotO, cart.yBodyRot);
        float horseYaw = net.minecraft.util.Mth.rotLerp(partial, mount.yBodyRotO, mount.yBodyRot);
        Vec3 horsePos = mount.getPosition(partial);
        Vec3 cartPos = cart.getPosition(partial);
        var harness = MountHarness.forMount(mount);
        float scale = MountHarness.mountScale(mount);
        Vec3 a = articulatedAnchor(harness.leftAnchor().scale(scale), horsePos, horseYaw, cartPos, cartYaw);
        Vec3 b = articulatedAnchor(harness.rightAnchor().scale(scale), horsePos, horseYaw, cartPos, cartYaw);
        var profile = cart.towingProfile();
        TowShaftFrame frame = new TowShaftFrame(left.get(), right.get(),
                harnessAnchor(harness.leftAnchor().scale(scale), profile.mountOffset(), profile.modelTurnDegrees()),
                harnessAnchor(harness.rightAnchor().scale(scale), profile.mountOffset(), profile.modelTurnDegrees()))
                .aimAt(a.add(b).scale(.5));
        draw(pose, buffer, frame.leftBase(), frame.leftTip(), light);
        draw(pose, buffer, frame.rightBase(), frame.rightTip(), light);
        // The wooden frame keeps its dimensions; the bindings allow the harness to turn inside it.
        drawLashing(pose, buffer, frame.leftTip(), a, light);
        drawLashing(pose, buffer, frame.rightTip(), b, light);
    }

    public static Vec3 articulatedAnchor(Vec3 anchor, Vec3 horsePosition, float horseYaw,
                                          Vec3 cartPosition, float cartYaw) {
        Vec3 world = new Vec3(-anchor.x, anchor.y, -anchor.z)
                .yRot((float)Math.toRadians(-horseYaw)).add(horsePosition);
        return world.subtract(cartPosition).yRot((float)Math.toRadians(cartYaw));
    }

    public static void render(PoseStack poseStack, MultiBufferSource bufferSource, GeoModel<?> model,
                              Vec3 mountOffset, LivingEntity mount, int packedLight) {
        render(poseStack, bufferSource, model, "shaft_left", "shaft_right", mountOffset,
                180.0F, mount, packedLight);
    }

    public static void render(PoseStack poseStack, MultiBufferSource bufferSource, GeoModel<?> model,
                              String leftAnchor, String rightAnchor, Vec3 mountOffset,
                              float modelTurnDegrees, LivingEntity mount, int packedLight) {
        Optional<Vec3> left = SiegeRopeAnchors.modelPosition(model, leftAnchor);
        Optional<Vec3> right = SiegeRopeAnchors.modelPosition(model, rightAnchor);
        if (left.isEmpty() || right.isEmpty()) {
            return;
        }

        MountHarness harness = MountHarness.forMount(mount);
        float scale = MountHarness.mountScale(mount);
        Vec3 mountLeft = harnessAnchor(harness.leftAnchor().scale(scale), mountOffset,
                modelTurnDegrees);
        Vec3 mountRight = harnessAnchor(harness.rightAnchor().scale(scale), mountOffset,
                modelTurnDegrees);

        poseStack.pushPose();
        draw(poseStack, bufferSource, left.get(), mountLeft, packedLight);
        draw(poseStack, bufferSource, right.get(), mountRight, packedLight);
        poseStack.popPose();
    }

    private static void draw(PoseStack poseStack, MultiBufferSource bufferSource,
                             Vec3 start, Vec3 end, int packedLight) {
        RopeRenderer.render(poseStack, bufferSource, SHAFT_TEXTURE, start, end,
                start.distanceTo(end), packedLight, SHAFT_WIDTH);
    }

    private static void drawLashing(PoseStack poseStack, MultiBufferSource bufferSource,
                                    Vec3 start, Vec3 end, int packedLight) {
        RopeRenderer.render(poseStack, bufferSource, LASHING_TEXTURE, start, end,
                start.distanceTo(end), packedLight, .5F / 16);
    }

    private static Vec3 harnessAnchor(Vec3 harnessLocal, Vec3 mountOffset,
                                      float modelTurnDegrees) {
        double longitudinalDirection = Math.cos(Math.toRadians(modelTurnDegrees));
        return new Vec3(
                -longitudinalDirection * mountOffset.x - harnessLocal.x,
                harnessLocal.y + mountOffset.y,
                longitudinalDirection * (harnessLocal.z + mountOffset.z));
    }
}
