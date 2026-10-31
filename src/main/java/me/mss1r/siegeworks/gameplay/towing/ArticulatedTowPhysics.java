package me.mss1r.siegeworks.gameplay.towing;

import me.mss1r.axiomata.collision.StructureTransform;
import me.mss1r.axiomata.collision.system.StructureTerrainCollision;
import me.mss1r.axiomata.collision.system.StructureMotionSystem;
import me.mss1r.siegeworks.entity.base.AbstractSiegeEntity;
import me.mss1r.siegeworks.gameplay.collision.SiegeTerrainCollision;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.phys.Vec3;

/** Ground trailer constraint: the axle rolls towards the hitch, rather than towing the horse in an arc. */
public final class ArticulatedTowPhysics {
    // A shaft hitch cannot fold sideways like a freely swivelling trailer coupling.
    public static final float MAX_JOINT_ANGLE = 30;
    private static final double EPS = 1E-5;
    public record Pose(Vec3 position, float yaw) {}

    private ArticulatedTowPhysics() {}

    public static Vec3 forward(float yaw) {
        return new Vec3(-Math.sin(Math.toRadians(yaw)), 0, Math.cos(Math.toRadians(yaw)));
    }

    public static float clampJointYaw(float cartYaw, float horseYaw) {
        return cartYaw + Mth.clamp(Mth.wrapDegrees(horseYaw - cartYaw), -MAX_JOINT_ANGLE, MAX_JOINT_ANGLE);
    }

    public static float steer(AbstractSiegeEntity cart, AbstractHorse horse, float wantedYaw) {
        float current = clampJointYaw(cart.getYRot(), horse.getYRot());
        // Unwrap around the horse, so looking across the rear +/-180 seam does not flip the hitch.
        float wantedAngle = Mth.wrapDegrees(current - cart.getYRot()) + Mth.wrapDegrees(wantedYaw - current);
        float target = cart.getYRot() + Mth.clamp(wantedAngle, -MAX_JOINT_ANGLE, MAX_JOINT_ANGLE);
        return Mth.approachDegrees(current, target, cart.getSteeringSpeedDegrees(horse));
    }
    private static Vec3 pivot(AbstractSiegeEntity cart, float yaw) {
        Vec3 p = cart.towingProfile().pivotOffset();
        return new Vec3(p.x, p.y, -p.z).yRot((float)Math.toRadians(-yaw));
    }
    public static double drawbarLength(AbstractSiegeEntity cart) {
        Vec3 offset = cart.towingProfile().mountOffset().subtract(cart.towingProfile().pivotOffset());
        return Math.hypot(offset.x, offset.z);
    }
    public static Pose preview(AbstractSiegeEntity cart, AbstractHorse horse, Vec3 horsePosition) {
        Vec3 axle = cart.position().add(pivot(cart, cart.getYRot()));
        Vec3 toHorse = new Vec3(horsePosition.x - axle.x, 0, horsePosition.z - axle.z);
        if (toHorse.lengthSqr() < 1E-8) return null;
        float yaw = (float)Math.toDegrees(Math.atan2(-toHorse.x, toHorse.z));
        if (Math.abs(Mth.wrapDegrees(horse.getYRot() - yaw)) > MAX_JOINT_ANGLE + .1) return null;
        Vec3 rootAtAxle = axle.subtract(pivot(cart, yaw));
        StructureTransform rotated = transform(cart, rootAtAxle, yaw);
        if (!SiegeTerrainCollision.canOccupy(cart, cart.collisionTransform(), rotated)) return null;
        double vertical = horsePosition.y - axle.y - cart.towingProfile().mountOffset().y;
        double length = drawbarLength(cart);
        if (Math.abs(vertical) > length - .01) return null;
        double horizontalLength = Math.sqrt(length * length - vertical * vertical);
        Vec3 wantedRoot = horsePosition.subtract(toHorse.normalize().scale(horizontalLength)).subtract(pivot(cart, yaw));
        Vec3 wanted = new Vec3(wantedRoot.x - rootAtAxle.x, 0, wantedRoot.z - rootAtAxle.z);
        Vec3 allowed = StructureTerrainCollision.clampMotionAt(cart, rotated, wanted);
        if (!sameHorizontal(allowed, wanted)) {
            Vec3 support = StructureTerrainCollision.clampMotionAt(cart, rotated, new Vec3(0, -.02, 0));
            if (support.y < -.019) return null;
            Vec3 up = StructureTerrainCollision.clampMotionAt(cart, rotated, new Vec3(0, cart.geometryStepHeight(), 0));
            StructureTransform raised = offset(rotated, up);
            Vec3 across = StructureTerrainCollision.clampMotionAt(cart, raised, wanted);
            if (!sameHorizontal(across, wanted)) return null;
            Vec3 down = StructureTerrainCollision.clampMotionAt(cart, offset(raised, across), new Vec3(0, -up.y, 0));
            allowed = up.add(across).add(down);
        }
        return new Pose(rootAtAxle.add(allowed), yaw);
    }
    private static boolean sameHorizontal(Vec3 a, Vec3 b) {
        return Math.abs(a.x - b.x) < EPS && Math.abs(a.z - b.z) < EPS;
    }
    private static StructureTransform transform(AbstractSiegeEntity cart, Vec3 pos, float yaw) {
        return new StructureTransform(pos.x, pos.y, pos.z, yaw + cart.towedModelTurnDegrees());
    }
    private static StructureTransform offset(StructureTransform pose, Vec3 delta) {
        return new StructureTransform(pose.x()+delta.x, pose.y()+delta.y, pose.z()+delta.z, pose.yawDegrees());
    }
    public static Vec3 limitAcceleration(AbstractSiegeEntity cart, AbstractHorse horse, Vec3 wanted) {
        if (horse.level().isClientSide && !horse.isControlledByLocalInstance()) return wanted;
        double speed = wanted.horizontalDistance();
        if (speed < EPS) return wanted;
        double previous = cart.towingController().lastHorseTravel().horizontalDistance();
        double maximum = Math.min(cart.getVelocity(horse), previous + cart.getDriveAcceleration(horse));
        double ratio = Math.min(1, Math.max(0, maximum) / speed);
        return new Vec3(wanted.x * ratio, wanted.y, wanted.z * ratio);
    }
    public static Vec3 constrain(AbstractSiegeEntity cart, AbstractHorse horse, Vec3 wanted) {
        if (horse.level().isClientSide && !horse.isControlledByLocalInstance()) return wanted;
        return constrainFrom(cart, horse, horse.position(), wanted);
    }
    private static Vec3 constrainFrom(AbstractSiegeEntity cart, AbstractHorse horse, Vec3 from, Vec3 wanted) {
        if (preview(cart, horse, from.add(wanted)) != null) return wanted;
        double low = 0, high = 1;
        for (int i = 0; i < 10; i++) {
            double middle = (low + high) * .5;
            Vec3 point = from.add(wanted.scale(middle));
            if (preview(cart, horse, point) != null) low = middle; else high = middle;
        }
        return wanted.scale(low);
    }
    public static void follow(AbstractSiegeEntity cart, AbstractHorse horse) {
        Vec3 previousHorse = cart.towingController().lastHorsePosition();
        if (previousHorse == null) previousHorse = horse.position();
        Vec3 link = horse.position().subtract(cart.position().add(pivot(cart, cart.getYRot())));
        float linkYaw = (float)Math.toDegrees(Math.atan2(-link.x, link.z));
        if (previousHorse.distanceToSqr(horse.position()) < EPS*EPS
                && Math.abs(link.length()-drawbarLength(cart)) < EPS
                && Math.abs(Mth.wrapDegrees(linkYaw-cart.getYRot())) < .001F) {
            cart.setCurrentDriveSpeed(0);
            cart.towingController().acceptHorsePosition(horse.position());
            return;
        }
        Vec3 accepted = previousHorse.add(constrainFrom(cart, horse, previousHorse, horse.position().subtract(previousHorse)));
        if (accepted.distanceToSqr(horse.position()) > EPS * EPS) {
            horse.setPos(accepted);
            horse.setDeltaMovement(0, horse.getDeltaMovement().y, 0);
            if (horse.getControllingPassenger() instanceof net.minecraft.server.level.ServerPlayer player)
                player.connection.send(new net.minecraft.network.protocol.game.ClientboundMoveVehiclePacket(horse));
        }
        Pose pose = preview(cart, horse, accepted);
        Vec3 before = cart.position();
        if (pose != null) {
            if (cart.level().isClientSide) cart.applyClientPredictedYaw(pose.yaw()); else cart.applyYaw(pose.yaw());
            cart.move(MoverType.SELF, pose.position().subtract(before));
            StructureMotionSystem.tickStructure(cart);
        }
        Vec3 travel = cart.position().subtract(before);
        cart.setCurrentDriveSpeed(travel.dot(forward(cart.getYRot())));
        cart.towingController().acceptHorsePosition(horse.position());
    }
    public static void tickGravity(AbstractSiegeEntity cart) {
        double wantedY = cart.getDeltaMovement().y - .08;
        AbstractHorse horse = cart.getTowingMount();
        if (horse != null) {
            Vec3 axle = cart.position().add(pivot(cart, cart.getYRot()));
            double horizontal = horse.position().subtract(axle).horizontalDistance();
            double length = drawbarLength(cart);
            double verticalRoom = Math.sqrt(Math.max(0, length * length - horizontal * horizontal));
            // The animal and axle can change height independently, within the physical link length.
            wantedY = Math.max(wantedY, horse.getY() - axle.y - verticalRoom);
            wantedY = Math.min(0, wantedY);
        }
        Vec3 allowed = SiegeTerrainCollision.clampMovement(cart, new Vec3(0, wantedY, 0));
        cart.setDeltaMovement(allowed);
        cart.move(MoverType.SELF, allowed);
    }
}
