package me.mss1r.siegeworks.entity.base;

import me.mss1r.siegeworks.gameplay.movement.SiegeMovementPhysics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import java.util.Optional;

final class SiegeAim {
    private static final String TAG_TRACKED_YAW = "TrackedYaw";
    private static final String TAG_TRACKED_PITCH = "TrackedPitch";
    private static final float AIM_CORRECTION_DEGREES = 10.0F;

    private final AbstractSiegeEntity siege;
    private float predictedYaw;
    private boolean predictingYaw;
    private boolean hasPassengerYawTarget;
    private float passengerYawTarget;
    private boolean hasPassengerPitchTarget;
    private float passengerPitchTarget;
    private boolean clientPitchInitialized;
    private float clientPitchTarget;
    private float clientPitch;
    private boolean renderedInitialized;
    private float previousRenderedYaw;
    private float previousRenderedPitch;
    private float renderedYaw;
    private float renderedPitch;
    private float lastRenderedTargetYaw;
    private float lastRenderedTargetPitch;

    SiegeAim(AbstractSiegeEntity siege) {
        this.siege = siege;
    }

    void save(CompoundTag tag) {
        tag.putFloat(TAG_TRACKED_YAW, trackedYaw());
        tag.putFloat(TAG_TRACKED_PITCH, trackedPitch());
    }

    void load(CompoundTag tag) {
        if (tag.contains(TAG_TRACKED_YAW)) {
            applyYaw(tag.getFloat(TAG_TRACKED_YAW));
        }
        if (tag.contains(TAG_TRACKED_PITCH)) {
            setTrackedPitch(tag.getFloat(TAG_TRACKED_PITCH));
            siege.setXRot(trackedPitch());
            siege.lastRiderPitch = trackedPitch();
        }
    }

    void tickClient(boolean localControl) {
        predictingYaw = false;
        if (siege.usesReinSteering() && siege.isTowed()) {
            // Match the three ticks used for position interpolation or the axle swings ahead.
            float yaw = siege.tickCount <= 1 ? siege.getTrackedYaw()
                    : Mth.rotLerp(1 / 3.0F, siege.getYRot(), siege.getTrackedYaw());
            siege.setYRot(yaw);
            siege.setYBodyRot(yaw);
            siege.setYHeadRot(yaw);
        } else if (localControl) {
            updateFromController();
            if (!siege.usesIndependentAimYaw()) {
                SiegeMovementPhysics.updateClientSteering(siege);
            }
            predictedYaw = trackedYaw();
            predictingYaw = true;
        } else {
            updateClientEntityRotation();
        }
        syncClientPitch();
    }

    void onServerYaw() {
        if (!predictingYaw || !siege.usesIndependentAimYaw() || !hasLocalPlayerControl()) return;
        // A small correction is usually our own input coming back a round trip late.
        float delta = Mth.wrapDegrees(trackedYaw() - predictedYaw);
        if (delta != 0 && Math.abs(delta) < AIM_CORRECTION_DEGREES) {
            setTrackedYaw(predictedYaw);
        }
    }

    void setTrackedYaw(float yaw) {
        siege.getEntityData().set(AbstractSiegeEntity.TRACKED_YAW, Mth.wrapDegrees(yaw));
    }

    float trackedYaw() {
        return siege.getEntityData().get(AbstractSiegeEntity.TRACKED_YAW);
    }

    private float clampPitch(float pitch) {
        return Mth.clamp(pitch, siege.getMinAimPitch(), siege.getMaxAimPitch());
    }

    void setTrackedPitch(float pitch) {
        siege.getEntityData().set(AbstractSiegeEntity.TRACKED_PITCH, clampPitch(pitch));
    }

    float trackedPitch() {
        return siege.getEntityData().get(AbstractSiegeEntity.TRACKED_PITCH);
    }

    void setPassengerTargetYaw(float yaw) {
        passengerYawTarget = Mth.wrapDegrees(yaw);
        hasPassengerYawTarget = true;
    }

    void setPassengerTargetPitch(float pitch) {
        passengerPitchTarget = clampPitch(pitch);
        hasPassengerPitchTarget = true;
    }

    void turnTowardsYaw(float targetYaw) {
        float currentYaw = Mth.wrapDegrees(siege.getYRot());
        float delta = Mth.wrapDegrees(Mth.wrapDegrees(targetYaw) - currentYaw);
        applyYaw(currentYaw + Mth.clamp(delta, -siege.getYawTurnSpeedDegrees(), siege.getYawTurnSpeedDegrees()));
    }

    void applyYaw(float yaw) {
        float normalizedYaw = Mth.wrapDegrees(yaw);
        setTrackedYaw(normalizedYaw);
        siege.setYRot(normalizedYaw);
        siege.setYHeadRot(normalizedYaw);
        siege.setYBodyRot(normalizedYaw);
        siege.lastRiderYaw = normalizedYaw;
    }

    void turnTowardsPitch(float targetPitch) {
        boolean predicted = siege.level().isClientSide && siege.usesIndependentAimPitch();
        float currentPitch = predicted ? clientPitch() : trackedPitch();
        float delta = clampPitch(targetPitch) - currentPitch;
        float next = siege.resolveAimPitch(currentPitch,
                currentPitch + Mth.clamp(delta, -siege.getPitchTurnSpeedDegrees(), siege.getPitchTurnSpeedDegrees()));
        if (predicted) {
            clientPitch = next;
        } else {
            setTrackedPitch(next);
            siege.setXRot(trackedPitch());
        }
        siege.lastRiderPitch = next;
    }

    void applyClientPitchInput(float delta) {
        if (!siege.level().isClientSide || !siege.usesIndependentAimPitch()) return;
        float current = clientPitch();
        float pending = clientPitchTarget - current + delta;
        clientPitchTarget = siege.resolveAimPitch(current,
                current + Mth.clamp(pending, -siege.getPitchTurnSpeedDegrees(), siege.getPitchTurnSpeedDegrees()));
    }

    float clientPitchTarget() {
        initializeClientPitch();
        return clientPitchTarget;
    }

    float clientPitch() {
        initializeClientPitch();
        return clientPitch;
    }

    private void initializeClientPitch() {
        if (clientPitchInitialized) return;
        clientPitch = trackedPitch();
        clientPitchTarget = clientPitch;
        clientPitchInitialized = true;
    }

    private void syncClientPitch() {
        if (!siege.usesIndependentAimPitch()) return;
        initializeClientPitch();
        if (!siege.animatesUnoccupiedPitchOnClient()
                && (siege.isTowed() || controllingPlayer().filter(Player::isLocalPlayer).isEmpty())) {
            clientPitch = trackedPitch();
            clientPitchTarget = clientPitch;
        }
    }

    void setClientPitch(float pitch) {
        initializeClientPitch();
        clientPitch = pitch;
        clientPitchTarget = pitch;
    }

    void passengerRemoved() {
        hasPassengerPitchTarget = false;
        if (siege.level().isClientSide && clientPitchInitialized) clientPitchTarget = clientPitch;
    }

    // The server can update the target before this tick. Start from the last rendered angle.
    void capturePreviousRenderState() {
        float currentYaw = siege.getAimingRenderYaw();
        float currentPitch = siege.getAimingRenderPitch();
        if (!renderedInitialized) {
            renderedYaw = currentYaw;
            renderedPitch = currentPitch;
            lastRenderedTargetYaw = currentYaw;
            lastRenderedTargetPitch = currentPitch;
            renderedInitialized = true;
        }
        previousRenderedYaw = lastRenderedTargetYaw;
        previousRenderedPitch = lastRenderedTargetPitch;
    }

    void updateRendered(float partialTick) {
        float targetYaw = siege.getAimingRenderYaw();
        float targetPitch = siege.getAimingRenderPitch();
        if (!renderedInitialized) {
            previousRenderedYaw = targetYaw;
            previousRenderedPitch = targetPitch;
            renderedYaw = targetYaw;
            renderedPitch = targetPitch;
            lastRenderedTargetYaw = targetYaw;
            lastRenderedTargetPitch = targetPitch;
            renderedInitialized = true;
            return;
        }

        lastRenderedTargetYaw = targetYaw;
        lastRenderedTargetPitch = targetPitch;
        float interpolation = Mth.clamp(partialTick, 0.0F, 1.0F);
        renderedYaw = Mth.wrapDegrees(previousRenderedYaw
                + Mth.wrapDegrees(targetYaw - previousRenderedYaw) * interpolation);
        renderedPitch = Mth.lerp(interpolation, previousRenderedPitch, targetPitch);
    }

    float renderedYaw() {
        if (!siege.isFullyBuilt()) {
            return siege.getAimingRenderYaw();
        }
        return renderedInitialized ? renderedYaw : siege.getAimingRenderYaw();
    }

    float renderedPitch() {
        if (!siege.isFullyBuilt()) {
            return siege.getAimingRenderPitch();
        }
        return renderedInitialized ? renderedPitch : siege.getAimingRenderPitch();
    }

    void updateFromController() {
        if (siege.isTowed()) {
            clearPassengerTargets();
            return;
        }

        Optional<Player> controller = controllingPlayer();
        if (controller.isEmpty()) {
            clearPassengerTargets();
            return;
        }

        Player player = controller.get();
        if (siege.usesIndependentAimYaw()) {
            siege.turnTowardsYaw(hasPassengerYawTarget
                    ? passengerYawTarget
                    : siege.getPassengerAimTargetYaw(player));
        }
        if (siege.usesIndependentAimPitch()) {
            siege.turnTowardsPitch(hasPassengerPitchTarget
                    ? passengerPitchTarget
                    : siege.getPassengerAimTargetPitch(player));
        } else {
            setTrackedPitch(player.getXRot());
            siege.setXRot(trackedPitch());
            siege.lastRiderPitch = trackedPitch();
        }
    }

    private void updateClientEntityRotation() {
        float targetYaw = trackedYaw();
        if (siege.usesIndependentAimYaw()) {
            // Undo LivingEntity's body turn or the chassis follows the turret.
            siege.setYBodyRot(siege.getYRot());
            siege.setYHeadRot(targetYaw);
            siege.lastRiderYaw = targetYaw;
            float pitch = trackedPitch();
            siege.setXRot(pitch);
            siege.lastRiderPitch = pitch;
            return;
        }

        float currentYaw = Mth.wrapDegrees(siege.getYRot());
        float yawDelta = Mth.wrapDegrees(targetYaw - currentYaw);
        float yaw;
        if (siege.tickCount < 2 || Math.abs(yawDelta) > 45.0F) {
            yaw = targetYaw;
            siege.yRotO = yaw;
        } else {
            float maxStep = Math.max(0.05F, siege.getYawTurnSpeedDegrees() * 1.35F);
            yaw = Mth.wrapDegrees(currentYaw + Mth.clamp(yawDelta, -maxStep, maxStep));
        }

        siege.setYRot(yaw);
        siege.setYHeadRot(yaw);
        siege.setYBodyRot(yaw);
        siege.lastRiderYaw = yaw;
        float pitch = trackedPitch();
        siege.setXRot(pitch);
        siege.lastRiderPitch = pitch;
    }

    void updateServerEntityRotation() {
        if (siege.usesIndependentAimYaw()) {
            siege.setYHeadRot(trackedYaw());
            siege.setYBodyRot(siege.getYRot());
            siege.lastRiderYaw = trackedYaw();
        } else {
            siege.setYHeadRot(trackedYaw());
            setTrackedYaw(siege.getYRot());
            siege.setYRot(siege.getYRot());
            siege.setYHeadRot(siege.getYRot());
            siege.setYBodyRot(siege.getYRot());
            siege.lastRiderYaw = siege.getYRot();
        }

        setTrackedPitch(siege.getXRot());
        siege.setXRot(siege.getXRot());
        siege.lastRiderPitch = siege.getXRot();
    }

    boolean hasLocalPlayerControl() {
        if (!siege.level().isClientSide) {
            return false;
        }
        for (Entity passenger : siege.getPassengers()) {
            boolean controls = siege.shouldPassengerControlRotation(passenger)
                    || siege.shouldPassengerControlMovement(passenger);
            if (!controls) {
                continue;
            }
            if (passenger instanceof Player player && player.isLocalPlayer()) {
                return true;
            }
            if (passenger.getFirstPassenger() instanceof Player player && player.isLocalPlayer()) {
                return true;
            }
        }
        return false;
    }

    boolean hasRemoteDirectOperator() {
        LivingEntity operator = siege.getControllingPassenger();
        return operator != null && !(operator instanceof Player)
                && siege.shouldPassengerControlRotation(operator);
    }

    void applyClientPredictedYaw(float yaw) {
        float normalizedYaw = Mth.wrapDegrees(yaw);
        siege.setYRot(normalizedYaw);
        siege.setYHeadRot(normalizedYaw);
        siege.setYBodyRot(normalizedYaw);
        siege.lastRiderYaw = normalizedYaw;
    }

    private Optional<Player> controllingPlayer() {
        for (Entity passenger : siege.getPassengers()) {
            if (passenger instanceof Player player && siege.shouldPassengerControlRotation(passenger)) {
                return Optional.of(player);
            }
            if (passenger.getFirstPassenger() instanceof Player player
                    && siege.shouldPassengerControlRotation(passenger)) {
                return Optional.of(player);
            }
        }
        return Optional.empty();
    }

    private void clearPassengerTargets() {
        hasPassengerYawTarget = false;
        hasPassengerPitchTarget = false;
    }
}
