package me.mss1r.siegeworks.client.projectile;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.ArmedModel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.ListModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import me.mss1r.siegeworks.entity.projectile.AbstractBoltProjectile;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Renders embedded bolts in the target model, matching vanilla's stuck-arrow approach. */
public final class StuckBoltLayer<T extends LivingEntity, M extends EntityModel<T>> extends RenderLayer<T, M> {
    private final CrossbowBoltRenderer<AbstractBoltProjectile> boltRenderer;
    private final List<ModelPart> modelRoots;
    private final Map<UUID, ModelAttachment> attachments = new HashMap<>();

    public StuckBoltLayer(EntityRendererProvider.Context context, LivingEntityRenderer<T, M> parent) {
        super(parent);
        this.boltRenderer = new CrossbowBoltRenderer<>(context);
        this.modelRoots = findModelRoots(parent.getModel());
    }

    @Override
    public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight, T target,
                       float limbSwing, float limbSwingAmount, float partialTick, float ageInTicks,
                       float netHeadYaw, float headPitch) {
        for (AbstractBoltProjectile bolt : ClientBoltAttachments.forTarget(target)) {
            if (bolt.isRemoved() || !bolt.isAttachedTo(target)) continue;
            if (bolt.shieldHand() != null) renderShieldBolt(poseStack, buffer, packedLight, target, bolt);
            else if (!modelRoots.isEmpty()) renderBolt(poseStack, buffer, packedLight, target, bolt);
        }
    }

    private void renderShieldBolt(PoseStack pose, MultiBufferSource buffer, int light,
                                  LivingEntity target, AbstractBoltProjectile bolt) {
        if (!(getParentModel() instanceof ArmedModel model)) return;
        var hand = bolt.shieldHand();
        var stack = target.getItemInHand(hand);
        if (stack.isEmpty()) return;
        var arm = hand == InteractionHand.MAIN_HAND ? target.getMainArm() : target.getMainArm().getOpposite();
        boolean left = arm == HumanoidArm.LEFT;
        var context = left ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND;
        var shield = Minecraft.getInstance().getItemRenderer().getModel(stack, target.level(), target, target.getId());

        // Follow the same hand and item transforms as ItemInHandLayer, including the lowered pose.
        pose.pushPose();
        model.translateToHand(arm, pose);
        pose.mulPose(Axis.XP.rotationDegrees(-90));
        pose.mulPose(Axis.YP.rotationDegrees(180));
        pose.translate((left ? -1 : 1) / 16F, .125F, -.625F);
        shield.getTransforms().getTransform(context).apply(left, pose);
        Vec3 point = bolt.getTargetLocalPosition();
        pose.translate(Mth.clamp(point.x, -.25, .25),
                Mth.clamp(point.y - target.getBbHeight() * .6, -.4, .4), -.35);
        boltRenderer.renderStuck(bolt, 0, 0, 1, pose, buffer, light);
        pose.popPose();
    }

    private void renderBolt(PoseStack poseStack, MultiBufferSource buffer, int packedLight,
                            LivingEntity target, AbstractBoltProjectile bolt) {
        ModelAttachment attachment = attachments.get(bolt.getUUID());
        if (attachment == null || attachment.targetId() != target.getId()) {
            attachment = createAttachment(poseStack, target, bolt);
            if (attachment == null) {
                return;
            }
            if (attachments.size() >= 256) {
                attachments.clear();
            }
            attachments.put(bolt.getUUID(), attachment);
        }

        if (attachment.parts().isEmpty()) {
            attachments.remove(bolt.getUUID());
            return;
        }

        poseStack.pushPose();
        for (ModelPart part : attachment.parts()) part.translateAndRotate(poseStack);
        poseStack.translate(
                attachment.localPosition().x,
                attachment.localPosition().y,
                attachment.localPosition().z);
        boltRenderer.renderStuck(
                bolt,
                attachment.localDirection().x,
                attachment.localDirection().y,
                attachment.localDirection().z,
                poseStack,
                buffer,
                packedLight);
        poseStack.popPose();
    }

    private ModelAttachment createAttachment(PoseStack poseStack, LivingEntity target,
                                             AbstractBoltProjectile bolt) {
        Vec3 storedPosition = bolt.getTargetLocalPosition();
        Vec3 storedDirection = bolt.getTargetLocalDirection().normalize();
        Vector3f modelPosition = new Vector3f(
                (float) storedPosition.x,
                1.501F - (float) storedPosition.y,
                -(float) storedPosition.z);
        Vector3f modelDirection = new Vector3f(
                (float) storedDirection.x,
                -(float) storedDirection.y,
                -(float) storedDirection.z).normalize();

        Matrix4f basePose = new Matrix4f(poseStack.last().pose());
        Vector3f renderedPosition = basePose.transformPosition(new Vector3f(modelPosition));
        Vector3f renderedDirection = basePose.transformDirection(new Vector3f(modelDirection)).normalize();
        AttachmentCandidate[] closest = new AttachmentCandidate[1];

        for (int rootIndex = 0; rootIndex < modelRoots.size(); rootIndex++) {
            int selectedRoot = rootIndex;
            modelRoots.get(rootIndex).visit(poseStack, (pose, path, cubeIndex, cube) -> {
                Matrix4f inverse = new Matrix4f(pose.pose()).invert();
                Vector3f partPosition = inverse.transformPosition(new Vector3f(renderedPosition));
                Vector3f nearest = new Vector3f(
                        Mth.clamp(partPosition.x * 16.0F, cube.minX, cube.maxX) / 16.0F,
                        Mth.clamp(partPosition.y * 16.0F, cube.minY, cube.maxY) / 16.0F,
                        Mth.clamp(partPosition.z * 16.0F, cube.minZ, cube.maxZ) / 16.0F);
                Vector3f nearestRendered = pose.pose().transformPosition(new Vector3f(nearest));
                float distance = nearestRendered.distanceSquared(renderedPosition);
                if (closest[0] == null || distance < closest[0].distanceSquared()) {
                    Vector3f partDirection = inverse.transformDirection(new Vector3f(renderedDirection)).normalize();
                    closest[0] = new AttachmentCandidate(
                            distance, selectedRoot, path, cubeIndex, nearest, partDirection);
                }
            });
        }

        AttachmentCandidate candidate = closest[0];
        return candidate == null ? null : new ModelAttachment(
                target.getId(),
                partPath(modelRoots.get(candidate.rootIndex()), candidate.path()),
                candidate.localPosition(),
                candidate.localDirection());
    }

    static List<ModelPart> partPath(ModelPart root, String path) {
        List<ModelPart> parts = new ArrayList<>();
        ModelPart part = root;
        parts.add(part);
        for (String child : path.split("/")) {
            if (child.isEmpty()) continue;
            if (!part.hasChild(child)) return List.of();
            part = part.getChild(child);
            parts.add(part);
        }
        return List.copyOf(parts);
    }

    static List<ModelPart> findModelRoots(EntityModel<?> model) {
        if (model == null) {
            return List.of();
        }
        if (model instanceof HierarchicalModel<?> hierarchicalModel) {
            ModelPart root = hierarchicalModel.root();
            return root == null ? List.of() : List.of(root);
        }
        if (model instanceof ListModel<?> listModel) {
            List<ModelPart> roots = new ArrayList<>();
            listModel.parts().forEach(roots::add);
            return roots;
        }

        Set<ModelPart> parts = Collections.newSetFromMap(new IdentityHashMap<>());
        for (Class<?> type = model.getClass(); type != null && type != Object.class; type = type.getSuperclass()) {
            for (Field field : type.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || !ModelPart.class.isAssignableFrom(field.getType())) {
                    continue;
                }
                try {
                    field.setAccessible(true);
                    Object value = field.get(model);
                    if (value instanceof ModelPart part) {
                        parts.add(part);
                    }
                } catch (ReflectiveOperationException | RuntimeException ignored) {
                    // A model with inaccessible fields simply does not get stuck-bolt visuals.
                }
            }
        }

        Set<ModelPart> descendants = Collections.newSetFromMap(new IdentityHashMap<>());
        for (ModelPart part : parts) {
            part.getAllParts().skip(1).forEach(descendants::add);
        }
        parts.removeAll(descendants);
        return List.copyOf(parts);
    }

    private record AttachmentCandidate(float distanceSquared, int rootIndex, String path, int cubeIndex,
                                       Vector3f localPosition, Vector3f localDirection) {
    }

    private record ModelAttachment(int targetId, List<ModelPart> parts,
                                   Vector3f localPosition, Vector3f localDirection) {
    }

}
