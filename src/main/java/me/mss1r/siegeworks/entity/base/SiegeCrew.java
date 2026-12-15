package me.mss1r.siegeworks.entity.base;

import me.mss1r.siegeworks.api.SiegeOperatorRegistry;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

final class SiegeCrew {
    // Older saves call the last operator "Owner". Ownership now has its own tag.
    private static final String TAG_OPERATOR_UUID = "Owner";
    private Entity lastOperator;
    private UUID lastOperatorUuid;

    private final AbstractSiegeEntity siege;

    SiegeCrew(AbstractSiegeEntity siege) {
        this.siege = siege;
    }

    @Nullable
    Entity lastOperator() {
        if (lastOperator != null && !lastOperator.isRemoved()) {
            return lastOperator;
        }
        lastOperator = resolve(lastOperatorUuid);
        return lastOperator;
    }

    @Nullable
    UUID lastOperatorUuid() {
        return lastOperator != null ? lastOperator.getUUID() : lastOperatorUuid;
    }

    void remember(@Nullable Entity lastOperator) {
        this.lastOperator = lastOperator;
        lastOperatorUuid = lastOperator == null ? null : lastOperator.getUUID();
    }

    void save(CompoundTag tag) {
        UUID currentOperatorUuid = lastOperatorUuid();
        if (currentOperatorUuid != null) {
            tag.putUUID(TAG_OPERATOR_UUID, currentOperatorUuid);
        }
    }

    void load(CompoundTag tag) {
        lastOperatorUuid = tag.hasUUID(TAG_OPERATOR_UUID) ? tag.getUUID(TAG_OPERATOR_UUID) : null;
        lastOperator = resolve(lastOperatorUuid);
    }

    @Nullable
    private Entity resolve(@Nullable UUID uuid) {
        if (uuid == null) {
            return null;
        }
        if (uuid.equals(siege.getUUID())) {
            return siege;
        }
        if (siege.level() instanceof ServerLevel serverLevel) {
            return serverLevel.getEntity(uuid);
        }
        return lastOperator;
    }

    static boolean supportsDirectOperator(Entity entity) {
        return entity instanceof Player
                || entity instanceof LivingEntity living && SiegeOperatorRegistry.isRegisteredOperator(living);
    }

    boolean canOperate(LivingEntity operator) {
        return supportsDirectOperator(operator)
                && (siege.getPassengers().isEmpty() || siege.hasPassenger(operator));
    }

    boolean mount(LivingEntity operator) {
        if (isOperator(operator)) {
            return true;
        }
        return siege.canOperate(operator) && operator.startRiding(siege);
    }

    void dismount(LivingEntity operator) {
        if (!isOperator(operator)) {
            return;
        }
        siege.setMovementInput(0.0F, 0.0F);
        operator.stopRiding();
    }

    boolean isOperator(LivingEntity operator) {
        if (operator.getVehicle() == siege && siege.shouldPassengerControlMovement(operator)) {
            return true;
        }
        return operator == siege.getReinsHolder();
    }

    void setMovement(LivingEntity operator, float forward, float steering) {
        if (isOperator(operator)) {
            siege.setMovementInput(forward, steering);
        }
    }

    @Nullable
    Entity movementController() {
        for (Entity passenger : siege.getPassengers()) {
            if (siege.shouldPassengerControlMovement(passenger)
                    && (passenger instanceof LivingEntity || passenger.getFirstPassenger() instanceof Player)) {
                return passenger;
            }
        }
        return null;
    }

    @Nullable
    LivingEntity controllingPassenger() {
        for (Entity passenger : siege.getPassengers()) {
            if (!siege.shouldPassengerControlRotation(passenger)) {
                continue;
            }
            if (passenger.getFirstPassenger() instanceof LivingEntity livingPassenger) {
                return livingPassenger;
            }
            if (passenger instanceof LivingEntity livingPassenger) {
                return livingPassenger;
            }
        }
        return null;
    }

    void stopAfterControllerRemoved() {
        siege.setMovementInput(0.0F, 0.0F);
        siege.setCurrentDriveSpeed(0.0D);
        Vec3 movement = siege.getDeltaMovement();
        siege.setDeltaMovement(0.0D, movement.y, 0.0D);
    }
}
