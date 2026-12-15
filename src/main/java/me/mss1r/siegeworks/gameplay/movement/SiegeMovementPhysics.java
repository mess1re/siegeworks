package me.mss1r.siegeworks.gameplay.movement;

import me.mss1r.siegeworks.entity.base.AbstractSiegeEntity;
import me.mss1r.siegeworks.entity.siege.CargoWagonEntity;
import me.mss1r.siegeworks.entity.siege.AbstractFieldGunEntity;
import me.mss1r.siegeworks.gameplay.crew.SiegePassengerPhysics;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import me.mss1r.axiomata.collision.StructureTransform;
import me.mss1r.siegeworks.gameplay.collision.SiegeTerrainCollision;
import net.minecraft.world.phys.Vec3;
import java.util.List;
import java.util.OptionalDouble;


public final class SiegeMovementPhysics {
    private SiegeMovementPhysics() {
    }

    private static void turnAboutPivot(AbstractSiegeEntity siege, float yawDelta, boolean clientPredicted) {
        Vec3 before = siege.towPivotWorldOffset();
        float previousYaw = siege.getYRot();
        StructureTransform previousPose = siege.collisionTransform();
        float yaw = previousYaw + yawDelta;
        if (clientPredicted) {
            siege.applyClientPredictedYaw(yaw);
        } else {
            siege.applyYaw(yaw);
        }

        Vec3 shift = before.subtract(siege.towPivotWorldOffset());
        StructureTransform turnedPose = shifted(siege.collisionTransform(), shift);
        // The pivot translates the vanilla wheel box directly, bypassing Entity.move.
        boolean wheelsBlocked = shift.lengthSqr() > 1.0E-12D && Entity.collideBoundingBox(
                siege, shift, siege.getBoundingBox(), siege.level(), List.of()).distanceToSqr(shift) > 1.0E-12D;
        if (wheelsBlocked || !SiegeTerrainCollision.canOccupy(siege, previousPose, turnedPose) || mountsStrike(siege, shift)) {
            if (clientPredicted) {
                siege.applyClientPredictedYaw(previousYaw);
            } else {
                siege.applyYaw(previousYaw);
            }
            return;
        }
        if (shift.lengthSqr() > 1.0E-12D) {
            siege.setPos(siege.getX() + shift.x, siege.getY(), siege.getZ() + shift.z);
        }
    }

    private static boolean mountsStrike(AbstractSiegeEntity siege, Vec3 shift) {
        for (AbstractHorse mount : siege.getTowingMounts()) {
            AABB standing = mount.getBoundingBox().deflate(MOUNT_CLEARANCE);
            Vec3 seat = mountSeat(siege, mount, shift);
            MountCollisionProbe probe = new MountCollisionProbe(siege, mount, seat, Vec3.ZERO);
            if (!probe.fits(probe.intrusion(standing), probe.boxAt(seat))) {
                return true;
            }
        }
        return false;
    }

    // Vanilla moves the vehicle without checking its passengers. Try sliding along either wall
    // if there's no room for the whole team to move diagonally.
    static Vec3 clampForMounts(AbstractSiegeEntity siege, Vec3 travel) {
        Vec3 flat = new Vec3(travel.x, 0.0D, travel.z);
        for (AbstractHorse mount : siege.getTowingMounts()) {
            if (flat.horizontalDistanceSqr() < 1.0E-12D) {
                break;
            }
            Vec3 seat = mountSeat(siege, mount, Vec3.ZERO);
            MountCollisionProbe probe = new MountCollisionProbe(siege, mount, seat, new Vec3(flat.x, travel.y, flat.z));
            double startingIntrusion = probe.intrusion(probe.boxAt(seat));
            Vec3 allowed = Vec3.ZERO;
            for (Vec3 way : new Vec3[]{flat, new Vec3(flat.x, 0.0D, 0.0D), new Vec3(0.0D, 0.0D, flat.z)}) {
                Vec3 reach = way.scale(furthestShare(probe, seat, startingIntrusion, way, travel.y));
                if (reach.horizontalDistanceSqr() > allowed.horizontalDistanceSqr()) {
                    allowed = reach;
                }
                if (allowed.horizontalDistanceSqr() >= flat.horizontalDistanceSqr() - 1.0E-12D) {
                    break;
                }
            }
            flat = allowed;
        }
        return new Vec3(flat.x, travel.y, flat.z);
    }

    private static double furthestShare(MountCollisionProbe probe, Vec3 seat, double startingIntrusion, Vec3 way, double rise) {
        if (way.horizontalDistanceSqr() < 1.0E-12D) {
            return 0.0D;
        }
        if (probe.fits(startingIntrusion, probe.boxAt(seat.add(way.x, rise, way.z)))) {
            return 1.0D;
        }
        double low = 0.0D;
        double high = 1.0D;
        for (int i = 0; i < MOUNT_SEARCH_STEPS; i++) {
            double middle = (low + high) * 0.5D;
            if (probe.fits(startingIntrusion, probe.boxAt(seat.add(way.x * middle, rise, way.z * middle)))) {
                low = middle;
            } else {
                high = middle;
            }
        }
        return low;
    }

    private static Vec3 mountSeat(AbstractSiegeEntity siege, Entity mount, Vec3 shift) {
        return siege.position().add(shift).add(SiegePassengerPhysics.rotatedSeatOffset(siege, mount));
    }

    // Reuse the block scan for the whole search. The next move needs a fresh scan.
    private static final class MountCollisionProbe {
        private final AbstractSiegeEntity siege;
        private final Entity mount;
        private final List<AABB> blocks;

        private MountCollisionProbe(AbstractSiegeEntity siege, Entity mount, Vec3 seat, Vec3 travel) {
            this.siege = siege;
            this.mount = mount;
            blocks = SiegePassengerPhysics.mountBlockParts(siege, mount, seat, travel);
        }

        private AABB boxAt(Vec3 seat) {
            Vec3 feet = SiegePassengerPhysics.mountFooting(siege, mount, seat, blocks);
            return mount.getBoundingBox().move(feet.subtract(mount.position())).deflate(MOUNT_CLEARANCE);
        }

        private boolean fits(double startingIntrusion, AABB to) {
            double inside = intrusion(to);
            return inside <= 0.0D || inside < startingIntrusion - 1.0E-9D;
        }

        private double intrusion(AABB box) {
            double volume = 0.0D;
            for (AABB part : blocks) {
                if (part.intersects(box)) {
                    AABB overlap = part.intersect(box);
                    volume += overlap.getXsize() * overlap.getYsize() * overlap.getZsize();
                }
            }
            return volume;
        }
    }

    private static StructureTransform shifted(StructureTransform pose, Vec3 shift) {
        return new StructureTransform(
                pose.x() + shift.x, pose.y(), pose.z() + shift.z, pose.yawDegrees());
    }

    public static void updateSiegeVelocity(AbstractSiegeEntity siege) {
        Entity passenger = siege.getMovementControllerPassenger();
        Entity operator = null;
        Player controller = null;

        if (passenger != null) {
            if (passenger instanceof Player player && siege.shouldPassengerControlMovement(passenger)) {
                operator = player;
                controller = player;
            } else if (passenger.getFirstPassenger() != null && passenger.getFirstPassenger() instanceof Player passengerRider
                    && siege.shouldPassengerControlMovement(passenger)) {
                operator = passenger;
                controller = passengerRider;
            } else if (passenger instanceof LivingEntity
                    && siege.shouldPassengerControlMovement(passenger)) {
                operator = passenger;
            }
        }

        float forwardInput = 0.0F;
        float steeringInput = 0.0F;
        boolean debugAutoDriving = operator == null && siege.isDebugAutoDriving();
        if (operator != null) {
            if (controller != null) {
                forwardInput = resolveForwardInput(siege, controller);
                steeringInput = resolveSteeringInput(siege, controller);
            } else {
                forwardInput = siege.getMovementInputForward();
                steeringInput = siege.getMovementInputSteering();
            }
        } else if (debugAutoDriving) {
            forwardInput = 1.0F;
        } else {
            siege.setMovementInput(0.0F, 0.0F);
        }

        double maximumSpeed = 0.0D;
        if (debugAutoDriving) {
            maximumSpeed = siege.getDebugAutoDriveVelocity();
        } else if (operator != null) {
            maximumSpeed = siege.getVelocity(operator);
        }
        double targetSpeed = maximumSpeed * forwardInput;
        if (targetSpeed < 0.0D) {
            targetSpeed *= siege.getReverseSpeedMultiplier();
        }

        double currentSpeed = siege.getCurrentDriveSpeed();
        CargoWagonEntity drawnWagon = siege instanceof CargoWagonEntity wagon && wagon.isTowed() ? wagon : null;
        boolean braking = drawnWagon != null && targetSpeed * currentSpeed < 0;
        if (braking) targetSpeed = 0;
        double speedStep = siege.getDriveDeceleration(operator);
        if (braking) speedStep *= 2;
        if (Math.abs(forwardInput) > 0.01F && !braking) {
            if (debugAutoDriving) {
                speedStep = siege.getDebugAutoDriveAcceleration();
            } else if (operator != null) {
                speedStep = siege.getDriveAcceleration(operator);
            }
        }
        boolean slowing = Math.abs(targetSpeed) < Math.abs(currentSpeed) || targetSpeed * currentSpeed < 0.0D;
        if (slowing && drawnWagon == null) {
            speedStep = Math.max(speedStep, siege.getRollingDeceleration());
        }
        currentSpeed = approach(currentSpeed, targetSpeed, speedStep);
        if (Math.abs(currentSpeed) < 1.0E-5D) {
            currentSpeed = 0.0D;
        }
        siege.setCurrentDriveSpeed(currentSpeed);

        if (drawnWagon != null) {
            moveDrawnWagon(drawnWagon, currentSpeed, steeringInput, operator);
            return;
        }

        boolean moving = Math.abs(currentSpeed) > 1.0E-5D;
        boolean pivoting = !moving && siege.canPivotInPlace(operator);
        float steeringSpeed = 0.0F;
        if (operator != null && moving) {
            steeringSpeed = scaleSteeringForTravel(
                    siege.getSteeringSpeedDegrees(operator), currentSpeed,
                    maximumSpeed, siege.getReverseSpeedMultiplier());
        } else if (operator != null && pivoting) {
            steeringSpeed = siege.getPivotSteeringSpeedDegrees(operator);
        }
        siege.setCurrentSteeringSpeed(steeringSpeed);

        if (siege instanceof AbstractFieldGunEntity gun && gun.isTowed()) {
            Vec3 before = gun.position();
            Vec3 heading = calculateMovementVector(1, gun.getVisualRotationYInDegrees());
            moveAlongHeading(gun, heading.scale(currentSpeed));
            double rolled = gun.position().subtract(before).dot(heading);
            if (moving && Math.abs(rolled) > 1.0E-5D && Math.abs(steeringInput) > 0.01F && steeringSpeed > 0) {
                float step = steeringSpeed * (float) Mth.clamp(rolled / Math.abs(currentSpeed), -1, 1);
                turnAboutPivot(gun, -steeringInput * step, false);
            }
            return;
        }
        OptionalDouble driverYaw = controller != null ? siege.freshDriverYaw() : OptionalDouble.empty();
        if (driverYaw.isPresent() && (moving || pivoting) && steeringSpeed > 0.0F) {
            // Turn toward the client's reported yaw at steering speed, with extra margin to catch up after a late
            // packet.
            float yawDelta = Mth.wrapDegrees((float) driverYaw.getAsDouble() - siege.getYRot());
            float limit = steeringSpeed * DRIVER_YAW_CATCH_UP;
            if (Math.abs(yawDelta) > 1.0E-3F) {
                turnAboutPivot(siege, Mth.clamp(yawDelta, -limit, limit), false);
            }
        } else if (Math.abs(steeringInput) > 0.01F && (moving || pivoting) && operator != null) {
            float travelDirection = moving && currentSpeed < 0.0D ? -1.0F : 1.0F;
            float yawDelta = -steeringInput * steeringSpeed * travelDirection;
            turnAboutPivot(siege, yawDelta, false);
        }

        moveAlongHeading(siege, calculateMovementVector(currentSpeed, siege.getVisualRotationYInDegrees()));
    }

    private static void moveAlongHeading(AbstractSiegeEntity siege, Vec3 horizontalVelocity) {
        Vec3 velocity = siege.getDeltaMovement();

        // onGround stays true after rolling off a ledge until we try moving down.
        double verticalVelocity = velocity.y - 0.08D;

        Vec3 newVelocity = new Vec3(horizontalVelocity.x, verticalVelocity, horizontalVelocity.z);
        Vec3 travel = clampForMounts(siege,
                SiegeTerrainCollision.clampMovement(siege, newVelocity));

        siege.setDeltaMovement(travel);
        siege.move(MoverType.SELF, travel);
    }

    private static void moveDrawnWagon(CargoWagonEntity wagon, double horseStep, float reins, Entity driver) {
        float previousAngle = wagon.frontAxleAngle();
        float angle = previousAngle;
        if (driver != null && (Math.abs(reins) > 0.01F || Math.abs(horseStep) > 1.0E-5D)) {
            // Only the animal steps sideways while standing. Limit that step by the
            // distance from the front pivot to the horse, including at full rein.
            float target = Mth.clamp(reins, -1, 1) * 35;
            float change = sidewaysTurn(wagon.draftLeadLength(), horseStep, wagon.getSteeringSpeedDegrees(driver));
            angle = Mth.approach(previousAngle, target, Math.min(change, Math.abs(target - previousAngle) * 0.17F));
            if (Math.abs(reins) < 0.01F && horseStep > 0) {
                // Loose reins: the animal carries on in its current world heading.
                // The chassis rolling up behind it gradually straightens the shafts.
                float catchUp = (float) Math.toDegrees(horseStep * Math.sin(Math.toRadians(previousAngle)) / wagon.wheelbase());
                angle = Mth.approach(previousAngle, 0, Math.abs(catchUp));
            }
            if (Math.abs(angle - target) < 0.001F) angle = target;
            if (angle != previousAngle) {
                wagon.setFrontAxleAngle(angle);
                if (mountsStrike(wagon, Vec3.ZERO) || !wagon.frontAxleFits(previousAngle)) {
                    angle = previousAngle;
                    wagon.setFrontAxleAngle(angle);
                }
            }
        }
        // Project the front-wheel step onto the rear wheels' rolling direction.
        // Only the accepted distance can turn the chassis; a blocked team cannot pivot.
        double steer = Math.toRadians(angle);
        Vec3 forward = calculateMovementVector(1, wagon.getVisualRotationYInDegrees());
        Vec3 wanted = forward.scale(horseStep * Math.cos(steer)).add(0, wagon.getDeltaMovement().y - 0.08D, 0);
        Vec3 allowed = clampForMounts(wagon, SiegeTerrainCollision.clampMovement(wagon, wanted));
        Vec3 before = wagon.position();
        wagon.setDeltaMovement(allowed);
        wagon.move(MoverType.SELF, allowed);
        double rearStep = wagon.position().subtract(before).dot(forward);
        float turn = (float) -Math.toDegrees(rearStep * Math.tan(steer) / wagon.wheelbase());
        if (Math.abs(turn) > 1.0E-5F) turnAboutPivot(wagon, turn, false);
        if (Math.abs(rearStep) < Math.abs(horseStep * Math.cos(steer)) * 0.9D) {
            wagon.setCurrentDriveSpeed(rearStep / Math.cos(steer));
        }
    }

    private static float sidewaysTurn(double lead, double speed, float turnRate) {
        double sideStep = Math.min(0.055D + Math.abs(speed) * 0.4D, lead * Math.toRadians(turnRate * 2));
        return (float) Math.toDegrees(Math.atan2(sideStep, lead));
    }

    public static float scaleSteeringForTravel(float maximumTurnDegrees, double currentSpeed,
                                               double maximumForwardSpeed, double reverseMultiplier) {
        double directionalMaximum = Math.abs(maximumForwardSpeed);
        if (currentSpeed < 0.0D) {
            directionalMaximum *= Mth.clamp(reverseMultiplier, 0.0D, 1.0D);
        }
        if (directionalMaximum <= 1.0E-8D) {
            return 0.0F;
        }
        double speedFraction = Mth.clamp(Math.abs(currentSpeed) / directionalMaximum, 0.0D, 1.0D);
        return (float) (Math.max(0.0F, maximumTurnDegrees) * speedFraction);
    }

    private static final int STEERING_SETTLE_TICKS = 10;
    private static final float STEERING_CORRECTION_SHARE = 0.15F;
    private static final float LEAST_STEERING_CORRECTION = 0.05F;
    private static final float DRIVER_YAW_CATCH_UP = 1.5F;
    private static final double MOUNT_CLEARANCE = 1.0E-3D;
    private static final int MOUNT_SEARCH_STEPS = 10;

    public static void updateClientSteering(AbstractSiegeEntity siege) {
        float steeringInput = siege.getMovementInputSteering();
        double currentSpeed = siege.getCurrentDriveSpeed();
        float steeringSpeed = siege.getCurrentSteeringSpeed();
        Entity operator = siege.getMovementControllerPassenger();

        boolean moving = Math.abs(currentSpeed) > 1.0E-5D;
        boolean pivoting = !moving && siege.canPivotInPlace(operator);
        if (Math.abs(steeringInput) > 0.01F && (moving || pivoting) && steeringSpeed > 0.0F) {
            float travelDirection = moving && currentSpeed < 0.0D ? -1.0F : 1.0F;
            float yawDelta = -steeringInput * steeringSpeed * travelDirection;
            turnAboutPivot(siege, yawDelta, true);
            siege.setClientSteeringIdleTicks(0);
            return;
        }

        // Give the server time to echo the last turn or the client steers back.
        int idle = siege.getClientSteeringIdleTicks() + 1;
        siege.setClientSteeringIdleTicks(idle);
        if (idle <= STEERING_SETTLE_TICKS) {
            return;
        }
        float yawDelta = Mth.wrapDegrees(siege.getTrackedYaw() - siege.getYRot());
        if (Math.abs(yawDelta) < LEAST_STEERING_CORRECTION) {
            return;
        }
        // Rotate about the steering pivot, or the engine slides sideways on its wheels.
        turnAboutPivot(siege, yawDelta * STEERING_CORRECTION_SHARE, true);
    }

    private static float resolveForwardInput(AbstractSiegeEntity siege, Player player) {
        float vanillaInput = Mth.clamp(player.zza, -1.0F, 1.0F);
        if (Math.abs(vanillaInput) > 0.01F) {
            return vanillaInput;
        }
        return siege.getMovementInputForward();
    }

    private static float resolveSteeringInput(AbstractSiegeEntity siege, Player player) {
        float vanillaInput = Mth.clamp(player.xxa, -1.0F, 1.0F);
        if (Math.abs(vanillaInput) > 0.01F) {
            return vanillaInput;
        }
        return siege.getMovementInputSteering();
    }

    private static double approach(double current, double target, double step) {
        double safeStep = Math.max(0.0D, step);
        if (current < target) {
            return Math.min(current + safeStep, target);
        }
        return Math.max(current - safeStep, target);
    }

    private static Vec3 calculateMovementVector(double forward, double yaw) {
        double yawRad = Math.toRadians(yaw);
        double x = -Math.sin(yawRad) * forward;
        double z = Math.cos(yawRad) * forward;
        return new Vec3(x, 0, z);
    }
}
