package me.mss1r.siegeworks.integration.recruits;

import com.talhanation.recruits.entities.AbstractRecruitEntity;
import me.mss1r.siegeworks.api.SiegeTransportControl;
import me.mss1r.siegeworks.entity.base.AbstractSiegeEntity;
import me.mss1r.siegeworks.entity.siege.SiegeTowerEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

final class RecruitBoarding {
    private static final Map<AbstractRecruitEntity, RecruitBoarding> PENDING = new WeakHashMap<>();
    private static final int BOARD_TIMEOUT_TICKS = 1200;
    private static final double BOARD_ARRIVAL_DISTANCE_SQR = 2.75D * 2.75D;
    private static final double BOARD_REACH_SQR = 6.0D * 6.0D;
    private static final double BOARD_LAST_RESORT_SQR = 16.0D * 16.0D;
    private static final int BOARD_STUCK_TICKS = 60;
    private static final double TOWER_RETURN_ENTRY_REACH_SQR = 0.75D * 0.75D;
    private static final double TOWER_RETURN_UPPER_LEVEL_OFFSET = 3.0D;

    private final UUID machineUuid;
    private final int createdTick;
    private final BlockPos moveOrder;
    private boolean overBridge;
    private boolean crossing;
    private Vec3 spot;
    private double closest = Double.MAX_VALUE;
    private int stuckSince;

    private RecruitBoarding(UUID machineUuid, int tick, BlockPos moveOrder, boolean overBridge) {
        this.machineUuid = machineUuid;
        this.createdTick = tick;
        this.stuckSince = tick;
        this.moveOrder = moveOrder;
        this.overBridge = overBridge;
    }

    static void clear() {
        PENDING.clear();
    }

    static boolean hasTowerTraffic(UUID tower) {
        return PENDING.values().stream().anyMatch(route -> route.overBridge && tower.equals(route.machineUuid));
    }

    static String description(AbstractRecruitEntity recruit) {
        RecruitBoarding route = PENDING.get(recruit);
        if (route == null) return null;
        return route.overBridge ? "returning to a tower" : "walking round to board a machine";
    }

    static boolean isBoarding(AbstractRecruitEntity recruit) {
        return PENDING.containsKey(recruit);
    }

    static boolean isBoardingOn(AbstractRecruitEntity recruit, AbstractSiegeEntity machine) {
        RecruitBoarding route = PENDING.get(recruit);
        return route != null && route.machineUuid.equals(machine.getUUID());
    }

    static boolean board(AbstractRecruitEntity recruit, AbstractSiegeEntity machine) {
        if (recruit.isPassenger()) return recruit.getVehicle() == machine;
        return start(recruit, machine, false);
    }

    static boolean returnToTower(AbstractRecruitEntity recruit, SiegeTowerEntity tower) {
        if (recruit.isPassenger()) return recruit.getVehicle() == tower && tower.isInteriorPassenger(recruit);
        return tower.reserveInteriorSeat(recruit) && start(recruit, tower, true);
    }

    private static boolean start(AbstractRecruitEntity recruit, AbstractSiegeEntity machine, boolean overBridge) {
        if (!(recruit.level() instanceof ServerLevel level)) return false;
        RecruitsSiegeTraversal.cancelLadderRoute(recruit, level);
        RecruitBoarding previous = PENDING.get(recruit);
        UUID id = machine.getUUID();
        if (previous != null) {
            boolean sameMachine = previous.machineUuid.equals(id);
            if (sameMachine && previous.overBridge == overBridge && !recruit.getShouldMovePos()) return true;
            // The caller has already reserved the new seat. Keep it when switching entrances.
            previous.release(recruit, level.getEntity(previous.machineUuid), sameMachine);
        }
        BlockPos order = previous == null ? null : previous.moveOrder;
        if (recruit.getShouldMovePos() && recruit.getMovePos() != null) {
            order = recruit.getMovePos().immutable();
        }
        PENDING.put(recruit, new RecruitBoarding(id, recruit.tickCount, order, overBridge));
        recruit.setShouldMovePos(false);
        recruit.shouldMount(!overBridge, overBridge ? id : null);
        recruit.setTarget(null);
        recruit.dismount = 0;
        RecruitsWalkOrders.stop(recruit);
        return true;
    }

    static boolean cancel(AbstractRecruitEntity recruit) {
        RecruitBoarding route = PENDING.get(recruit);
        if (route == null) return false;
        Entity machine = recruit.level() instanceof ServerLevel level ? level.getEntity(route.machineUuid) : null;
        route.abandon(recruit, machine);
        return true;
    }

    private void release(AbstractRecruitEntity recruit, Entity machine, boolean keepSeat) {
        if (machine instanceof SiegeTowerEntity tower) {
            if (overBridge) tower.cancelAutomatedReturn(recruit);
            if (!keepSeat) tower.cancelBoardingReservation(recruit);
        }
    }

    private void abandon(AbstractRecruitEntity recruit, Entity machine) {
        PENDING.remove(recruit);
        release(recruit, machine, false);
        recruit.shouldMount(false, null);
        RecruitsWalkOrders.stop(recruit);
        if (!recruit.isPassenger() && moveOrder != null && !recruit.getShouldMovePos()) {
            recruit.setMovePos(moveOrder);
            recruit.setShouldMovePos(true);
        }
    }

    static boolean tick(AbstractRecruitEntity recruit, ServerLevel level) {
        RecruitBoarding route = PENDING.get(recruit);
        if (route == null) return false;
        Entity entity = level.getEntity(route.machineUuid);
        if (entity != null && recruit.getVehicle() == entity) {
            route.release(recruit, entity, true);
            PENDING.remove(recruit);
            recruit.setShouldMount(false);
            return false;
        }
        if (!(entity instanceof AbstractSiegeEntity machine) || machine.isRemoved() || recruit.isPassenger()
                || recruit.tickCount - route.createdTick > BOARD_TIMEOUT_TICKS) {
            route.abandon(recruit, entity);
            return false;
        }
        return route.approach(recruit, machine);
    }

    private boolean approach(AbstractRecruitEntity recruit, AbstractSiegeEntity machine) {
        recruit.setShouldMovePos(false);
        if (overBridge && machine instanceof SiegeTowerEntity tower) {
            if (recruit.getY() > tower.getY() + TOWER_RETURN_UPPER_LEVEL_OFFSET) {
                SiegeTransportControl.ExitResult result = crossBridge(recruit, tower);
                if (result == SiegeTransportControl.ExitResult.IN_PROGRESS) return true;
                if (result == SiegeTransportControl.ExitResult.COMPLETE) {
                    mount(recruit, tower);
                } else {
                    abandon(recruit, tower);
                }
                return false;
            }
            tower.cancelAutomatedReturn(recruit);
            overBridge = false;
            spot = null;
            stuckSince = recruit.tickCount;
        }
        if (!machine.canAddPassenger(recruit)) {
            abandon(recruit, machine);
            return false;
        }
        recruit.clearTarget();
        recruit.dismount = 0;

        if (spot == null || recruit.tickCount % 20 == 0) {
            spot = machine.boardingSpot(recruit);
        }

        recruit.shouldMount(true, null);
        double toMachine = recruit.distanceToSqr(machine);
        if (toMachine < closest - 0.25D) {
            closest = toMachine;
            stuckSince = recruit.tickCount;
        }
        boolean stuck = recruit.tickCount - stuckSince > BOARD_STUCK_TICKS
                && toMachine <= BOARD_LAST_RESORT_SQR;

        if (!stuck && recruit.distanceToSqr(spot) > BOARD_ARRIVAL_DISTANCE_SQR
                && toMachine > BOARD_REACH_SQR) {
            if (RecruitsDebug.enabled() && recruit.tickCount % 20 == 0) {
                RecruitsDebug.tower(recruit, String.format("walking to board, %.1f to the spot, %.1f to it",
                        Math.sqrt(recruit.distanceToSqr(spot)),
                        Math.sqrt(recruit.distanceToSqr(machine))));
            }
            RecruitsWalkOrders.walkTo(recruit, spot, 1.15D);
            return true;
        }

        mount(recruit, machine);
        return false;
    }

    private void mount(AbstractRecruitEntity recruit, AbstractSiegeEntity machine) {
        RecruitsWalkOrders.stop(recruit);
        if (!recruit.startRiding(machine, true)) {
            abandon(recruit, machine);
            return;
        }
        PENDING.remove(recruit);
        recruit.dismount = 0;
        recruit.setShouldMount(false);
        RecruitsDebug.tower(recruit, "aboard");
    }

    private SiegeTransportControl.ExitResult crossBridge(AbstractRecruitEntity recruit, SiegeTowerEntity tower) {
        recruit.setShouldMount(false);
        recruit.setTarget(null);
        recruit.getLookControl().setLookAt(
                tower.getX(), tower.getY() + tower.getBbHeight() * 0.7D, tower.getZ(),
                30.0F, 30.0F);

        if (!crossing) {
            if (spot == null || recruit.tickCount % 20 == 0) {
                spot = tower.getAutomatedReturnApproach(recruit);
            }
            if (spot == null) {
                RecruitsWalkOrders.stop(recruit);
                RecruitsDebug.tower(recruit, "has no return approach to walk to");
                return SiegeTransportControl.ExitResult.IN_PROGRESS;
            }
            if (recruit.distanceToSqr(spot) > TOWER_RETURN_ENTRY_REACH_SQR
                    || !tower.beginAutomatedReturn(recruit)) {
                RecruitsWalkOrders.walkTo(recruit, spot, 1.15D);
                return SiegeTransportControl.ExitResult.IN_PROGRESS;
            }
            RecruitsWalkOrders.stop(recruit);
            crossing = true;
        }

        return tower.advanceAutomatedReturn(recruit);
    }
}
