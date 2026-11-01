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
import net.minecraft.world.level.Level;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.WeakHashMap;

/** Ground trailer constraint: the axle rolls towards the hitch, rather than towing the horse in an arc. */
public final class ArticulatedTowPhysics {
    private static final double EPS = 1E-5;
    private static final Map<Level, Map<Integer, Integer>> PENDING = new WeakHashMap<>();
    public record Pose(Vec3 position, float yaw) {}

    private ArticulatedTowPhysics() {}

    public static void queue(AbstractSiegeEntity cart, AbstractHorse horse) {
        synchronized (PENDING) {
            PENDING.computeIfAbsent(cart.level(), ignored -> new LinkedHashMap<>()).put(cart.getId(), horse.getId());
        }
    }

    public static void finishLevelTick(Level level) {
        Map<Integer, Integer> pairs;
        synchronized (PENDING) { pairs = PENDING.remove(level); }
        if (pairs == null) return;
        for (var pair : pairs.entrySet()) {
            if (level.getEntity(pair.getKey()) instanceof AbstractSiegeEntity cart
                    && level.getEntity(pair.getValue()) instanceof AbstractHorse horse
                    && cart.isAlive() && horse.isAlive() && cart.getTowingMount() == horse) {
                follow(cart, horse);
                me.mss1r.siegeworks.gameplay.movement.SiegeMovementPhysics.updateWheelRotation(cart);
            }
        }
    }

    public static Vec3 forward(float yaw) {
        return new Vec3(-Math.sin(Math.toRadians(yaw)), 0, Math.cos(Math.toRadians(yaw)));
    }

    public static float clampJointYaw(AbstractSiegeEntity cart, AbstractHorse horse, float horseYaw) {
        float limit = cart.towingController().maximumJointAngle(horse);
        return cart.getYRot() + Mth.clamp(Mth.wrapDegrees(horseYaw - cart.getYRot()), -limit, limit);
    }

    public static float steer(AbstractSiegeEntity cart, AbstractHorse horse, float wantedYaw) {
        float limit = cart.towingController().maximumJointAngle(horse);
        float current = clampJointYaw(cart, horse, horse.getYRot());
        // Unwrap around the horse, so looking across the rear +/-180 seam does not flip the hitch.
        float wantedAngle = Mth.wrapDegrees(current - cart.getYRot()) + Mth.wrapDegrees(wantedYaw - current);
        float target = cart.getYRot() + Mth.clamp(wantedAngle, -limit, limit);
        return Mth.approachDegrees(current, target, cart.getSteeringSpeedDegrees(horse));
    }
    private static Vec3 pivot(AbstractSiegeEntity cart, float yaw) {
        Vec3 p = cart.towingProfile().pivotOffset();
        return new Vec3(p.x, p.y, -p.z).yRot((float)Math.toRadians(-yaw));
    }
    public static double drawbarLength(AbstractSiegeEntity cart) {
        return new Vec3(0, 0, -cart.towingProfile().mountOffset().z).distanceTo(cart.towingProfile().shafts().hinge());
    }
    public static Vec3 shaftHingeWorld(AbstractSiegeEntity cart) {
        return cart.position().add(cart.towingProfile().shafts().hinge().yRot((float)Math.toRadians(-cart.getYRot())));
    }
    public static double shaftReach(TowingProfile profile, double rise) {
        Vec3 hinge = profile.shafts().hinge();
        double forward = -profile.mountOffset().z - hinge.z;
        double lengthSq = forward * forward + hinge.y * hinge.y;
        double vertical = rise - hinge.y;
        return Math.abs(vertical) >= Math.sqrt(lengthSq) ? Double.NaN : Math.sqrt(lengthSq - vertical * vertical);
    }
    public static double shaftPitch(TowingProfile profile, double rise) {
        Vec3 hinge = profile.shafts().hinge();
        return Math.atan2(rise - hinge.y, shaftReach(profile, rise))
                - Math.atan2(-hinge.y, -profile.mountOffset().z - hinge.z);
    }
    public static Pose preview(AbstractSiegeEntity cart, AbstractHorse horse, Vec3 horsePosition) {
        Vec3 axle = cart.position().add(pivot(cart, cart.getYRot()));
        Vec3 toHorse = new Vec3(horsePosition.x - axle.x, 0, horsePosition.z - axle.z);
        if (toHorse.lengthSqr() < 1E-8) return null;
        float yaw = (float)Math.toDegrees(Math.atan2(-toHorse.x, toHorse.z));
        Vec3 rootAtAxle = axle.subtract(pivot(cart, yaw));
        rootAtAxle = new Vec3(rootAtAxle.x, plannedHeight(cart, horse, horsePosition), rootAtAxle.z);
        StructureTransform rotated = transform(cart, rootAtAxle, yaw);
        if (!SiegeTerrainCollision.canOccupy(cart, cart.collisionTransform(), rotated)) return null;
        double reach = shaftReach(cart.towingProfile(), horsePosition.y - rootAtAxle.y);
        if (Double.isNaN(reach)) return null;
        Vec3 wantedRoot = horsePosition.subtract(toHorse.normalize().scale(cart.towingProfile().shafts().hinge().z + reach));
        Vec3 wanted = new Vec3(wantedRoot.x - rootAtAxle.x, 0, wantedRoot.z - rootAtAxle.z);
        Vec3 allowed = StructureTerrainCollision.clampMotionAt(cart, rotated, wanted);
        if (!sameHorizontal(allowed, wanted)) {
            double step = cart.geometryStepHeight();
            Vec3 support = StructureTerrainCollision.clampMotionAt(cart, rotated, new Vec3(0, -step, 0));
            // A horse already on the step can partly lift the carriage through its shafts.
            // It still needs ground within step reach, and a clear landing, to roll onto the obstacle.
            if (support.y <= -step + EPS) return null;
            Vec3 up = StructureTerrainCollision.clampMotionAt(cart, rotated, new Vec3(0, cart.geometryStepHeight(), 0));
            StructureTransform raised = offset(rotated, up);
            double raisedReach = shaftReach(cart.towingProfile(), horsePosition.y - raised.y());
            if (Double.isNaN(raisedReach)) return null;
            Vec3 raisedTarget = horsePosition.subtract(toHorse.normalize().scale(cart.towingProfile().shafts().hinge().z + raisedReach));
            Vec3 raisedWanted = new Vec3(raisedTarget.x - rootAtAxle.x, 0, raisedTarget.z - rootAtAxle.z);
            Vec3 across = StructureTerrainCollision.clampMotionAt(cart, raised, raisedWanted);
            if (!sameHorizontal(across, raisedWanted)) return null;
            Vec3 down = StructureTerrainCollision.clampMotionAt(cart, offset(raised, across), new Vec3(0, -up.y, 0));
            double landingY = raised.y() + down.y;
            double landingReach = shaftReach(cart.towingProfile(), horsePosition.y - landingY);
            if (Double.isNaN(landingReach)) return null;
            Vec3 landingTarget = horsePosition.subtract(toHorse.normalize().scale(cart.towingProfile().shafts().hinge().z + landingReach));
            Vec3 landingWanted = new Vec3(landingTarget.x - rootAtAxle.x, 0, landingTarget.z - rootAtAxle.z);
            Vec3 landingAcross = StructureTerrainCollision.clampMotionAt(cart, offset(rotated, up.add(down)), landingWanted);
            if (!sameHorizontal(landingAcross, landingWanted)) return null;
            allowed = up.add(landingAcross).add(down);
        }
        return new Pose(rootAtAxle.add(allowed), yaw);
    }
    private static boolean sameHorizontal(Vec3 a, Vec3 b) {
        return Math.abs(a.x - b.x) < EPS && Math.abs(a.z - b.z) < EPS;
    }
    private static boolean supported(AbstractSiegeEntity cart) {
        return StructureTerrainCollision.clampMotionAt(cart, cart.collisionTransform(), new Vec3(0, -.02, 0)).y > -.019;
    }

    private static double plannedHeight(AbstractSiegeEntity cart, AbstractHorse horse, Vec3 horsePosition) {
        Vec3 previous = cart.towingController().lastHorsePosition();
        double horseFall = previous == null ? 0 : horsePosition.y - previous.y;
        // A ridden animal is simulated by its client. Advance the airborne carriage with the
        // same received fall step, rather than a second gravity clock fighting vehicle packets.
        double wanted = !supported(cart) && !horse.onGround() && horseFall <= EPS
                ? Math.min(0, horseFall) : Math.min(0, cart.getDeltaMovement().y - .08);
        return cart.getY() + StructureTerrainCollision.clampMotionAt(cart, cart.collisionTransform(), new Vec3(0, wanted, 0)).y;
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
        double ratio = speed < EPS ? 1 : Math.min(1, cart.getVelocity(horse) / speed);
        Vec3 target = new Vec3(wanted.x * ratio, 0, wanted.z * ratio);
        Vec3 previous = cart.towingController().lastHorseTravel().multiply(1, 0, 1);
        if (previous.lengthSqr() > cart.getVelocity(horse) * cart.getVelocity(horse))
            previous = previous.normalize().scale(cart.getVelocity(horse));
        Vec3 change = target.subtract(previous);
        double rate = target.lengthSqr() < previous.lengthSqr()
                ? cart.getDriveDeceleration(horse) : cart.getDriveAcceleration(horse);
        // Bound changes of direction too: a magnitude-only cap allows instant sideways impulses from A/D.
        double amount = change.length();
        Vec3 result = amount <= rate ? target : previous.add(change.scale(rate / amount));
        return new Vec3(result.x, wanted.y, result.z);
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
        if (cart.level().isClientSide) {
            cart.yRotO = cart.yBodyRotO = cart.getYRot();
        }
        Vec3 previousHorse = cart.towingController().lastHorsePosition();
        if (previousHorse == null) previousHorse = horse.position();
        Vec3 link = horse.position().subtract(shaftHingeWorld(cart));
        Vec3 direction = horse.position().subtract(cart.position());
        float linkYaw = (float)Math.toDegrees(Math.atan2(-direction.x, direction.z));
        if (previousHorse.distanceToSqr(horse.position()) < EPS*EPS
                && Math.abs(link.length()-drawbarLength(cart)) < EPS
                && Math.abs(Mth.wrapDegrees(linkYaw-cart.getYRot())) < .001F
                && (supported(cart) || !horse.onGround())) {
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
        cart.setDeltaMovement(travel);
        cart.setCurrentDriveSpeed(travel.dot(forward(cart.getYRot())));
        cart.towingController().acceptHorsePosition(horse.position());
    }
    public static void tickGravity(AbstractSiegeEntity cart) {
        double wantedY = cart.getDeltaMovement().y - .08;
        Vec3 allowed = SiegeTerrainCollision.clampMovement(cart, new Vec3(0, wantedY, 0));
        cart.setDeltaMovement(allowed);
        cart.move(MoverType.SELF, allowed);
    }
}
