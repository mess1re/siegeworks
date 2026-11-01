package me.mss1r.siegeworks.client.harness;

import com.mojang.blaze3d.vertex.PoseStack;
import me.mss1r.siegeworks.Siegeworks;
import me.mss1r.siegeworks.client.rope.RopeRenderer;
import me.mss1r.siegeworks.client.rope.SiegeRopeAnchors;
import me.mss1r.siegeworks.gameplay.towing.TowShaftFrame;
import me.mss1r.siegeworks.gameplay.towing.ArticulatedTowPhysics;
import me.mss1r.siegeworks.gameplay.towing.DraftHarnessGeometry;
import com.mojang.math.Axis;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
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

    private static final float SHAFT_WIDTH = (float)TowShaftFrame.WIDTH;

    private TowShaftRenderer() {
    }

    public static void renderArticulated(PoseStack pose, MultiBufferSource buffer,
                                        me.mss1r.siegeworks.entity.base.AbstractSiegeEntity cart,
                                        LivingEntity mount, float partial, int light) {
        var profile = cart.towingProfile();
        var harness = MountHarness.forMount(mount);
        var dimensions = DraftHarnessGeometry.forMount(mount);
        float scale = MountHarness.mountScale(mount);
        TowShaftFrame rest = dimensions.frame(profile, scale);
        Vec3 hinge = profile.shafts().hinge();
        double rise = mount.getPosition(partial).y - cart.getPosition(partial).y;
        double pitch = ArticulatedTowPhysics.shaftPitch(profile, rise);
        if (!Double.isFinite(pitch)) return;
        // One transform owns both shafts and the yoke. The animal turns inside this frame.
        pose.pushPose();
        pose.translate(hinge.x, hinge.y, hinge.z);
        pose.mulPose(Axis.XP.rotation((float)-pitch));
        pose.translate(-hinge.x, -hinge.y, -hinge.z);
        draw(pose, buffer, rest.leftBase(), rest.leftTip(), light);
        draw(pose, buffer, rest.rightBase(), rest.rightTip(), light);
        pose.pushPose();
        // Match LivingEntityRenderer's -1.501 translation and cancel GeckoLib's +0.01 model offset.
        pose.translate(0, 1.501 * scale - .01, -profile.mountOffset().z);
        pose.scale(scale, -scale, -scale);
        harness.model().render(pose, buffer.getBuffer(RenderType.entityCutoutNoCull(harness.texture())),
                light, OverlayTexture.NO_OVERLAY);
        pose.popPose();
        pose.popPose();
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

    private static Vec3 harnessAnchor(Vec3 harnessLocal, Vec3 mountOffset,
                                      float modelTurnDegrees) {
        double longitudinalDirection = Math.cos(Math.toRadians(modelTurnDegrees));
        return new Vec3(
                -longitudinalDirection * mountOffset.x - harnessLocal.x,
                harnessLocal.y + mountOffset.y,
                longitudinalDirection * (harnessLocal.z + mountOffset.z));
    }
}
