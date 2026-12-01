package me.mss1r.siegeworks.client.entity;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import me.mss1r.siegeworks.client.harness.TowShaftRenderer;
import me.mss1r.siegeworks.client.rope.SiegeRopeAnchors;
import me.mss1r.siegeworks.entity.base.AbstractSiegeEntity;
import me.mss1r.siegeworks.gameplay.towing.DraftHarness;
import me.mss1r.siegeworks.gameplay.towing.TowShafts;
import me.mss1r.siegeworks.gameplay.towing.TowingProfile;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.BakedGeoModel;
import software.bernie.geckolib.cache.object.GeoBone;
//? if <1.21 {
/*import software.bernie.geckolib.core.animatable.GeoAnimatable;
*///?} else {
import software.bernie.geckolib.animatable.GeoAnimatable;
//?}
import software.bernie.geckolib.model.GeoModel;

public abstract class TowedSiegeRenderer<T extends AbstractSiegeEntity & GeoAnimatable>
        extends SiegeConstructionRenderer<T> {
    private final TowShaftRenderer shaftRenderer;

    protected TowedSiegeRenderer(EntityRendererProvider.Context renderManager, GeoModel<T> model) {
        this(renderManager, model, TowShaftRenderer.SIEGE);
    }

    protected TowedSiegeRenderer(EntityRendererProvider.Context renderManager, GeoModel<T> model,
                                TowShaftRenderer shaftRenderer) {
        super(renderManager, model);
        this.shaftRenderer = shaftRenderer;
    }

    @Override
    public boolean shouldShowName(T animatable) {
        return false;
    }

    @Override
    //? if <1.21 {
    /*public void renderRecursively(PoseStack poses, T entity, GeoBone bone, RenderType type,
                                  MultiBufferSource buffers, VertexConsumer buffer, boolean isReRender,
                                  float partialTick, int light, int overlay, float red, float green, float blue, float alpha) {
    *///?} else {
    public void renderRecursively(PoseStack poses, T entity, GeoBone bone, RenderType type,
                                  MultiBufferSource buffers, VertexConsumer buffer, boolean isReRender,
                                  float partialTick, int light, int overlay, int color) {
    //?}
        // The detachable fitting for each animal is authored under its left shaft anchor.
        if (shaftRenderer == TowShaftRenderer.SIEGE && bone.getName().startsWith("shaft_left")) {
            TowingProfile profile = entity.towingProfile();
            if (profile == null) return;
            var slots = profile.mountSlots();
            for (int i = entity.getTowingMounts().size(); i < slots.size(); i++) {
                if (slots.get(i).leftAnchor().equals(bone.getName())) return;
            }
        }
        //? if <1.21 {
        /*super.renderRecursively(poses, entity, bone, type, buffers, buffer, isReRender, partialTick, light, overlay, red, green, blue, alpha);
        *///?} else {
        super.renderRecursively(poses, entity, bone, type, buffers, buffer, isReRender, partialTick, light, overlay, color);
        //?}
    }

    @Override
    //? if <1.21 {
    /*public void postRender(PoseStack poseStack, T animatable, BakedGeoModel model,
                           MultiBufferSource bufferSource, VertexConsumer buffer, boolean isReRender,
                           float partialTick, int packedLight, int packedOverlay,
                           float red, float green, float blue, float alpha) {
    *///?} else {
    public void postRender(PoseStack poseStack, T animatable, BakedGeoModel model,
                           MultiBufferSource bufferSource, VertexConsumer buffer, boolean isReRender,
                           float partialTick, int packedLight, int packedOverlay, int packedColor) {
    //?}
        //? if <1.21 {
        /*super.postRender(poseStack, animatable, model, bufferSource, buffer, isReRender, partialTick,
                packedLight, packedOverlay, red, green, blue, alpha);
        *///?} else {
        super.postRender(poseStack, animatable, model, bufferSource, buffer, isReRender, partialTick,
                packedLight, packedOverlay, packedColor);
        //?}

        if (isReRender) {
            return;
        }

        Matrix4f entityFrame = animatable.isTowed() ? new Matrix4f(poseStack.last().pose()) : null;
        poseStack.pushPose();
        enterModelSpace(poseStack, animatable, partialTick);
        renderInModelSpace(poseStack, animatable, bufferSource, partialTick, packedLight);
        if (entityFrame != null) {
            Matrix4f entityToModel = new Matrix4f(poseStack.last().pose()).invert().mul(entityFrame);
            renderTowShafts(poseStack, animatable, bufferSource, entityToModel, partialTick, packedLight);
        }
        poseStack.popPose();
    }

    protected void renderInModelSpace(PoseStack poseStack, T animatable,
                                      MultiBufferSource bufferSource, float partialTick,
                                      int packedLight) {
    }

    private void enterModelSpace(PoseStack poseStack, T animatable, float partialTick) {
        float ageInTicks = animatable.tickCount + partialTick;
        float bodyRotation = Mth.rotLerp(partialTick, animatable.yBodyRotO, animatable.yBodyRot);

        //? if <1.21 {
        /*applyRotations(animatable, poseStack, ageInTicks, bodyRotation, partialTick);
        *///?} else {
        applyRotations(animatable, poseStack, ageInTicks, bodyRotation, partialTick, animatable.getScale());
        //?}
        poseStack.translate(0.0F, 0.01F, 0.0F);
    }

    private void renderTowShafts(PoseStack poseStack, T animatable,
                                 MultiBufferSource bufferSource, Matrix4f entityToModel,
                                 float partialTick, int packedLight) {
        TowingProfile profile = animatable.towingProfile();
        if (profile == null) {
            return;
        }

        var mounts = animatable.getTowingMounts();
        for (int index = 0; index < mounts.size() && index < profile.mountSlots().size(); index++) {
            AbstractHorse mount = mounts.get(index);
            TowingProfile.MountSlot slot = profile.mountSlots().get(index);
            var left = SiegeRopeAnchors.modelPosition(getGeoModel(), slot.leftAnchor());
            var right = SiegeRopeAnchors.modelPosition(getGeoModel(), slot.rightAnchor());
            if (left.isEmpty() || right.isEmpty()) continue;

            Vec3 origin = animatable.getPosition(partialTick);
            var sockets = DraftHarness.forMount(mount).shaftSeats(mount, partialTick, shaftRenderer.halfHeight()).map(world -> {
                Vec3 offset = world.subtract(origin);
                Vector3f local = entityToModel.transformPosition(offset.toVector3f());
                return new Vec3(local.x, local.y, local.z);
            });
            shaftRenderer.render(poseStack, bufferSource,
                    TowShafts.between(new TowShafts.Pair(left.get(), right.get()), sockets), packedLight);
        }
    }

    @Override
    //? if <1.21 {
    /*protected void applyRotations(T animatable, PoseStack poseStack, float ageInTicks,
                                  float rotationYaw, float partialTick) {
        applyBaseRotations(animatable, poseStack, ageInTicks, rotationYaw, partialTick, 1);
    *///?} else {
    protected void applyRotations(T animatable, PoseStack poseStack, float ageInTicks,
                                  float rotationYaw, float partialTick, float nativeScale) {
        applyBaseRotations(animatable, poseStack, ageInTicks, rotationYaw, partialTick, nativeScale);
        //?}

        if (animatable.isTowed()) {
            poseStack.mulPose(Axis.YP.rotationDegrees(animatable.towedModelTurnDegrees()));
        }
    }

    protected void applyBaseRotations(T animatable, PoseStack poseStack, float ageInTicks,
                                      float rotationYaw, float partialTick, float nativeScale) {
        //? if <1.21 {
        /*super.applyRotations(animatable, poseStack, ageInTicks, rotationYaw, partialTick);
        *///?} else {
        super.applyRotations(animatable, poseStack, ageInTicks, rotationYaw, partialTick, nativeScale);
        //?}
    }
}
