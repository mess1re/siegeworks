package me.mss1r.siegeworks.integration.epicfight;

import me.mss1r.siegeworks.gameplay.firearm.FirearmActions;
import me.mss1r.siegeworks.client.firearm.FirearmAnimation;
import me.mss1r.siegeworks.item.FirearmItem;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import yesman.epicfight.api.animation.Joint;
import yesman.epicfight.api.animation.JointTransform;
import yesman.epicfight.api.animation.Pose;
import yesman.epicfight.api.model.Armature;
import yesman.epicfight.api.utils.math.OpenMatrix4f;
import yesman.epicfight.gameasset.Animations;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

import java.util.Map;

/** Applies the firearm pose to EF's torso and articulated arms over its locomotion layer. */
public final class EpicFirearmRig {
    private static final String[] STANCE = {"Root", "Thigh_R", "Leg_R", "Knee_R", "Thigh_L", "Leg_L", "Knee_L"};
    private static final String[] BRACED_JOINTS = {"Chest", "Head", "Shoulder_R", "Shoulder_L"};
    private static final float VIEWMODEL_FORWARD = .25F;
    private static final float VIEWMODEL_DROP = .05F;

    public record Frame(Pose pose, Map<String, FirearmAnimation.Part> equipment, Vector3f offset,
                        boolean showOffhand, ItemStack material) {}

    private EpicFirearmRig() {}

    public static Frame sample(LivingEntityPatch<?> patch, float partialTick) {
        return sample(patch, partialTick, false);
    }

    static Frame sampleView(LivingEntityPatch<?> patch, float partialTick) {
        return sample(patch, partialTick, true);
    }

    private static Frame sample(LivingEntityPatch<?> patch, float partialTick, boolean viewSpace) {
        var entity = patch.getOriginal();
        Pose pose = viewSpace ? Animations.BIPED_IDLE.get().getRawPose(0)
                : patch.getClientAnimator().baseLayer.getEnabledPose(patch, true, partialTick);
        String action = EpicFirearmAnimations.activeAction(entity);
        if (!FirearmAnimation.holds(entity) || !viewSpace && entity.isUsingItem()
                && entity.getUsedItemHand() == InteractionHand.OFF_HAND) {
            return new Frame(pose, Map.of(), new Vector3f(), true, ItemStack.EMPTY);
        }

        if (!viewSpace && entity.getMainHandItem().getItem() instanceof FirearmItem gun) {
            return EpicFirearmPlayback.sample(patch, pose, gun.wheellock(), action, partialTick);
        }
        return procedural(patch, pose, action, partialTick, viewSpace);
    }

    static Frame procedural(LivingEntityPatch<?> patch, Pose pose, String action, float partialTick, boolean viewSpace) {
        var entity = patch.getOriginal();
        boolean left = entity.getMainArm() == HumanoidArm.LEFT;
        float sign = left ? -1 : 1;
        if (!viewSpace && action.equals("GUARD")) {
            float stride = EpicFirearmMotion.guardStride(entity, partialTick);
            if (stride > 0) braceShoulders(patch.getArmature(), pose, stride);
        }
        var motion = EpicFirearmMotion.sample(patch, pose, action, viewSpace, partialTick);
        Armature armature = patch.getArmature();
        poseTorso(pose, -sign * motion.turn(), motion.lean(), motion.loading(), viewSpace);
        OpenMatrix4f[] base = armature.getPoseAsTransformMatrix(pose, false);
        Arm mainArm = new Arm(armature, base, left ? "L" : "R");
        Arm supportArm = new Arm(armature, base, left ? "R" : "L");
        Vector3f main = toArmature(EpicFirearmMotion.point(motion.gun(), motion.mainGrip()), sign);
        Vector3f support = toArmature(motion.support(), sign);
        float workWeight = motion.rightWorking();
        if (workWeight > 0) {
            Vector3f hold = new Vector3f(main);
            main.lerp(support, workWeight);
            support.lerp(hold, workWeight);
            lookAtWork(pose, sign, motion);
        }
        Vector3f offset = viewSpace ? new Vector3f(0, -VIEWMODEL_DROP, -VIEWMODEL_FORWARD) : new Vector3f();
        float relaxed = viewSpace ? 0 : motion.relaxedOffhand();
        // Keep both contacts on the prop as the shoulders move during a step.
        for (int i = 0; workWeight < 1 && i < 10; i++) {
            boolean moved = mainArm.fit(main, offset);
            if (relaxed < 1) moved |= supportArm.fit(support, offset);
            if (!moved) break;
        }
        offset.mul(1 - workWeight);
        if (workWeight > 0) {
            Matrix4f chest = matrix(base[armature.searchJointByName("Chest").getId()]);
            mainArm.reachUp(pose, chest, main, workWeight);
        }
        Matrix4f stock = new Matrix4f().rotationY(Mth.PI).scale(sign, 1, 1)
                .rotate(motion.gun().rotation()).scale(sign, 1, 1);
        // Keep the gun-side elbow outside the ribs when the grip crosses the chest.
        float reachAcross = viewSpace ? 0 : motion.loading();
        Vector3f elbow = new Vector3f(sign * (.24F + .59F * reachAcross), -1, .52F - .24F * reachAcross);
        // With the arm hanging down, bend the elbow back so the fist stays in line with the stock.
        if (relaxed > 0) elbow.lerp(new Vector3f(0, 0, 1), relaxed);
        if (workWeight > 0) elbow.lerp(new Vector3f(sign, -.65F, -.32F), workWeight);
        mainArm.solve(pose, main.add(offset), elbow, stock);
        support.add(offset);
        if (viewSpace && motion.relaxedOffhand() > 0) {
            float retraction = VIEWMODEL_FORWARD * motion.relaxedOffhand();
            Joint chest = armature.searchJointByName("Chest");
            supportArm.retract(pose, matrix(base[chest.getId()]), retraction);
            support.z += retraction;
        }
        if (relaxed < 1) {
            Vector3f bend = new Vector3f(-sign * .28F, -1, .51F);
            if (relaxed == 0) supportArm.solve(pose, support, bend);
            else {
                Pose working = new Pose();
                supportArm.solve(working, support, bend);
                Pose blended = Pose.interpolatePose(working, pose, relaxed);
                for (String name : working.getJointTransformData().keySet()) pose.putJointData(name, blended.orElseEmpty(name));
            }
        }
        return new Frame(pose, motion.equipment(), offset, motion.showOffhand(), motion.material());
    }

    static void upperBody(Armature rig, Pose base, Pose clip, boolean left) {
        var root = rig.searchJointByName("Root");
        var torso = rig.searchJointByName("Torso");
        var parent = rig.getBoundTransformFor(base, root);
        Matrix4f body = matrix(rig.getBoundTransformFor(clip, torso));
        // The feet follow EF. Rebase the chest on the current pelvis so strafing
        // doesn't rotate the hands away from the gun.
        if (left) body.scale(-1, 1, 1).scaleLocal(-1, 1, 1);
        local(base, torso, matrix(parent), body);
        clip.getJointTransformData().forEach((name, value) -> {
            if (name.equals("Root") || name.equals("Torso") || name.startsWith("Thigh")
                    || name.startsWith("Leg") || name.startsWith("Knee")) return;
            var joint = value.copy();
            if (left) {
                joint.translation().x *= -1;
                joint.rotation().y *= -1;
                joint.rotation().z *= -1;
                if (name.endsWith("_R") || name.endsWith("_L"))
                    name = name.substring(0, name.length() - 1) + (name.endsWith("_R") ? "L" : "R");
            }
            base.putJointData(name, joint);
        });
    }

    static void plantFeet(LivingEntityPatch<?> patch, Pose base, Pose clip, float partial) {
        var entity = patch.getOriginal();
        if (entity.onGround() && !entity.isPassenger() && !entity.isCrouching()) {
            float planted = 1 - EpicFirearmMotion.guardStride(entity, partial);
            if (planted > 0) {
                Pose stance = planted == 1 ? clip : Pose.interpolatePose(base, clip, planted);
                for (String name : STANCE) base.putJointData(name, stance.orElseEmpty(name));
            }
        }
    }

    static Frame shoulderCycle(LivingEntityPatch<?> patch, Pose base, boolean left, boolean wheellock, float frame, float partial) {
        Armature rig = patch.getArmature();
        var animation = wheellock ? EpicFirearmAnimations.ARQUEBUS_SHOULDER : EpicFirearmAnimations.HAND_CANNON_SHOULDER;
        Pose clip = animation.get().getRawPose(frame / 20);
        plantFeet(patch, base, clip, partial);
        upperBody(rig, base, clip, left);
        // The hand cannon holds the same sight line while the fuse burns.
        float cycle = wheellock || frame < 14 ? frame : Math.max(14, frame - FirearmActions.HAND_CANNON_SHOT_TICK);
        float sight = Mth.clamp(cycle / 8, 0, 1) * Mth.clamp((37 - cycle) / 10, 0, 1);
        if (sight > 0) {
            Vec3 look = patch.getOriginal().getViewVector(partial);
            Vector3f direction = new Matrix4f().rotationY(Mth.PI).mul(matrix(patch.getModelMatrix(partial)))
                    .invert().transformDirection(new Vector3f((float) look.x, (float) look.y, (float) look.z)).normalize();
            float yaw = (float) Mth.atan2(-direction.x, -direction.z);
            float pitch = (float) Math.asin(Mth.clamp(direction.y, -1, 1));
            Joint chest = rig.searchJointByName("Chest");
            Matrix4f keyed = matrix(rig.getBoundTransformFor(base, chest));
            Matrix4f aimed = new Matrix4f().rotateY(yaw * sight).rotateX(pitch * sight).mul(keyed)
                    .setTranslation(keyed.m30(), keyed.m31(), keyed.m32());
            local(base, chest, matrix(rig.getBoundTransformFor(base, rig.searchJointByName("Torso"))), aimed);
        }
        Joint tool = rig.searchJointByName(left ? "Tool_L" : "Tool_R");
        Matrix4f palm = matrix(rig.getBoundTransformFor(base, tool));
        float sign = left ? -1 : 1;
        Quaternionf angle = new Matrix4f().rotationY(Mth.PI).scale(sign, 1, 1)
                .mul(palm).scale(sign, 1, 1).getNormalizedRotation(new Quaternionf());
        float slide = cycle <= 37 ? 0 : cycle < 40 ? .7F * (cycle - 37) / 3 : .7F + .3F * (cycle - 40) / 4;
        float scale = wheellock ? .7F : 1;
        Vector3f grip = wheellock
                ? new Vector3f(0, -2.35F, -10.5F).lerp(new Vector3f(0, .35F, -2.7F), slide)
                : new Vector3f(0, -.7F, -4).lerp(new Vector3f(0, .15F, 2), slide);
        boolean igniting = !wheellock && frame >= 16 && frame < 34;
        Vector3f origin = toArmature(palm.getTranslation(new Vector3f()), sign).mul(16)
                .sub(angle.transform(grip.mul(scale)));
        return new Frame(base, Map.of("weapon", new FirearmAnimation.Part(origin, angle, scale)),
                new Vector3f(), cycle >= 39 || igniting, ItemStack.EMPTY);
    }

    private static void lookAtWork(Pose pose, float sign, EpicFirearmMotion.Frame motion) {
        Vector3f hand = motion.support();
        Vector3f focus = EpicFirearmMotion.point(motion.gun(), new Vector3f(0, 1.46F, 20.25F));
        float high = Mth.clamp((focus.y - 1.4F) * 4, 0, 1);
        focus.lerp(EpicFirearmMotion.point(motion.gun(), new Vector3f(1, 1, -7)), 1 - high);
        focus.lerp(hand, .4F);
        float yaw = (float) Mth.atan2(sign * focus.x, focus.z);
        float pitch = (float) Mth.atan2(focus.y - 1.63F, Math.hypot(focus.x, focus.z));
        JointTransform head = pose.orElseEmpty("Head").copy();
        Quaternionf look = new Quaternionf().rotationYXZ(Mth.clamp(yaw, -.85F, .85F),
                Mth.clamp(pitch, -.68F, .35F), 0);
        head.rotation().rotateX(-(7 + motion.lean() + .45F * Math.abs(motion.turn())) * Mth.DEG_TO_RAD)
                .mul(new Quaternionf().slerp(look, motion.rightWorking()));
        pose.putJointData("Head", head);
    }

    private static void braceShoulders(Armature rig, Pose pose, float stride) {
        // EF swings the shoulders in opposite directions during a sprint. Both hands share one stock here.
        Pose idle = Animations.BIPED_IDLE.get().getRawPose(0);
        Joint torso = rig.searchJointByName("Torso");
        Joint root = rig.searchJointByName("Root");
        Matrix4f body = matrix(rig.getBoundTransformFor(pose, torso));
        Vector3f bodyPosition = body.getTranslation(new Vector3f());
        Quaternionf rest = matrix(rig.getBoundTransformFor(idle, torso)).getNormalizedRotation(new Quaternionf());
        Quaternionf turn = body.getNormalizedRotation(new Quaternionf()).slerp(rest, .45F * stride);
        local(pose, torso, matrix(rig.getBoundTransformFor(pose, root)), body.rotation(turn).setTranslation(bodyPosition));
        for (String name : BRACED_JOINTS) {
            var joint = pose.orElseEmpty(name).copy();
            joint.rotation().slerp(idle.orElseEmpty(name).rotation(), (name.equals("Head") ? .65F : .85F) * stride);
            pose.putJointData(name, joint);
        }
    }

    private static void poseTorso(Pose pose, float turn, float lean, float loading, boolean viewSpace) {
        Quaternionf twist = new Quaternionf().rotationYXZ(turn * Mth.DEG_TO_RAD, -lean * Mth.DEG_TO_RAD, 0);
        JointTransform chest = pose.orElseEmpty("Chest").copy();
        chest.rotation().mul(twist);
        if (viewSpace) {
            // Move the shoulders and both grips together in the camera view.
            chest.translation().y -= VIEWMODEL_DROP + EpicFirearmMotion.LOAD_VIEW_DROP * loading;
            chest.translation().z -= VIEWMODEL_FORWARD + EpicFirearmMotion.LOAD_VIEW_FORWARD * loading;
        }
        pose.putJointData("Chest", chest);
        JointTransform head = pose.orElseEmpty("Head").copy();
        head.rotation().premul(twist.conjugate());
        if (!viewSpace) {
            float focus = loading * (7 + lean + .45F * Math.abs(turn));
            head.rotation().rotateX(focus * Mth.DEG_TO_RAD);
        }
        pose.putJointData("Head", head);
    }

    private static Vector3f toArmature(Vector3f point, float sign) {
        return new Vector3f(-sign * point.x, point.y, -point.z);
    }

    static final class Arm {
        final Joint collar, upper, forearm, wrist, elbow;
        final Matrix4f shoulder;
        final Vector3f origin;
        final float upperLength, forearmLength;
        final float restFlex;

        Arm(Armature armature, OpenMatrix4f[] base, String side) {
            collar = armature.searchJointByName("Shoulder_" + side);
            upper = armature.searchJointByName("Arm_" + side);
            forearm = armature.searchJointByName("Hand_" + side);
            wrist = armature.searchJointByName("Tool_" + side);
            elbow = armature.searchJointByName("Elbow_" + side);
            shoulder = matrix(base[collar.getId()]);
            origin = position(base[upper.getId()]);
            upperLength = position(forearm.getLocalTransform()).length();
            forearmLength = position(wrist.getLocalTransform()).length();
            restFlex = matrix(forearm.getLocalTransform()).getEulerAnglesXYZ(new Vector3f()).x;
        }

        void reachUp(Pose pose, Matrix4f chest, Vector3f target, float weight) {
            float lift = weight * Mth.clamp((target.y - origin.y - .22F) * .38F, 0, .095F);
            if (lift == 0) return;
            shoulder.m31(shoulder.m31() + lift);
            origin.y += lift;
            local(pose, collar, chest, shoulder);
        }

        void retract(Pose pose, Matrix4f chest, float distance) {
            shoulder.m32(shoulder.m32() + distance);
            origin.z += distance;
            local(pose, collar, chest, shoulder);
        }

        boolean fit(Vector3f target, Vector3f offset) {
            Vector3f delta = new Vector3f(target).add(offset).sub(origin);
            float distance = delta.length();
            float reach = upperLength + forearmLength - .014F;
            if (distance <= reach + .00001F) return false;
            offset.sub(delta.mul((distance - reach) / distance));
            return true;
        }

        void solve(Pose pose, Vector3f target, Vector3f bendHint) {
            solve(pose, target, bendHint, null);
        }

        void solve(Pose pose, Vector3f target, Vector3f bendHint, Matrix4f tool) {
            Vector3f axis = new Vector3f(target).sub(origin);
            float distance = Mth.clamp(axis.length(), Math.abs(upperLength - forearmLength) + .002F,
                    upperLength + forearmLength - .002F);
            if (axis.lengthSquared() < 1e-8F) axis.set(0, -1, 0);
            axis.normalize();

            Vector3f bend = bendHint.sub(new Vector3f(axis).mul(bendHint.dot(axis)));
            if (bend.lengthSquared() < 1e-8F) {
                if (Math.abs(axis.z) > .9F) bend.set(axis).cross(1, 0, 0);
                else bend.set(axis).cross(0, 0, 1);
            }
            bend.normalize();
            float along = (upperLength * upperLength - forearmLength * forearmLength + distance * distance) / (2 * distance);
            float height = (float) Math.sqrt(Math.max(0, upperLength * upperLength - along * along));
            Vector3f elbowPosition = new Vector3f(origin).fma(along, axis).fma(height, bend);
            Vector3f wristPosition = new Vector3f(origin).fma(distance, axis);
            Vector3f upperDirection = new Vector3f(elbowPosition).sub(origin).normalize();
            Vector3f forearmDirection = new Vector3f(wristPosition).sub(elbowPosition).normalize();
            // Both bones share the same elbow hinge. Independent shortest-arc
            // rotations twist the sleeves in opposite directions when the arm bends.
            Vector3f hinge = upperDirection.cross(forearmDirection, new Vector3f()).normalize();
            Matrix4f upperGlobal = bone(hinge, upperDirection, origin);
            Matrix4f forearmGlobal = bone(hinge, forearmDirection, elbowPosition);
            local(pose, upper, shoulder, upperGlobal);
            local(pose, forearm, upperGlobal, forearmGlobal);
            if (tool == null) pose.putJointData(wrist.getName(), JointTransform.empty());
            else local(pose, wrist, forearmGlobal, tool.setTranslation(wristPosition));
            // EF's elbow weights follow the upper arm. Its own ranged poses
            // extend this joint along the upper bone as the forearm folds.
            JointTransform crease = JointTransform.empty();
            float flex = (float) Math.acos(Mth.clamp(upperDirection.dot(forearmDirection), -1, 1));
            crease.translation().z = -.16F * Mth.clamp((flex - restFlex) / Mth.HALF_PI, 0, 1);
            pose.putJointData(elbow.getName(), crease);
        }
    }

    private static Matrix4f bone(Vector3f hinge, Vector3f direction, Vector3f origin) {
        Vector3f cross = hinge.cross(direction, new Vector3f());
        return new Matrix4f(new Matrix3f(hinge, direction, cross)).setTranslation(origin);
    }

    static void local(Pose pose, Joint joint, Matrix4f parent, Matrix4f global) {
        Matrix4f delta = matrix(joint.getLocalTransform()).invert().mul(new Matrix4f(parent).invert()).mul(global);
        pose.putJointData(joint.getName(), JointTransform.fromMatrixWithoutScale(epic(delta)));
    }

    private static Vector3f position(OpenMatrix4f matrix) {
        return new Vector3f(matrix.m30, matrix.m31, matrix.m32);
    }

    static Matrix4f matrix(OpenMatrix4f matrix) {
        return OpenMatrix4f.exportToMojangMatrix(matrix);
    }

    static OpenMatrix4f epic(Matrix4f matrix) {
        return OpenMatrix4f.importFromMojangMatrix(matrix);
    }
}
