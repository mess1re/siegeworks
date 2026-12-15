package me.mss1r.siegeworks.gameplay.crew.tower;

import me.mss1r.siegeworks.entity.siege.SiegeTowerEntity;
import me.mss1r.siegeworks.gameplay.crew.tower.TowerCrewRoster.Seat;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import java.util.UUID;
import java.util.function.Predicate;

public final class TowerBoarding {
    private final SiegeTowerEntity tower;
    private final Predicate<Entity> canDrive;
    private final TowerCrewRoster roster;
    // startRiding calls canAddOperator before we can commit the driver seat.
    private UUID pendingDriver;

    public TowerBoarding(SiegeTowerEntity tower, TowerCrewRoster roster, Predicate<Entity> canDrive) {
        this.tower = tower;
        this.canDrive = canDrive;
        this.roster = roster;
    }

    public InteractionResult boardDriver(Player player) {
        if (player.getVehicle() == tower) {
            return InteractionResult.SUCCESS;
        }

        UUID uuid = player.getUUID();
        if (!roster.driverSlotAvailable(uuid)) {
            return InteractionResult.SUCCESS;
        }

        roster.clearReservation(uuid);

        pendingDriver = uuid;
        try {
            if (!player.startRiding(tower)) {
                return InteractionResult.PASS;
            }
        } finally {
            pendingDriver = null;
        }

        roster.assignDriver(uuid);
        tower.setOperator(player);
        return InteractionResult.SUCCESS;
    }

    public InteractionResult boardPusher(Player player) {
        if (player.getVehicle() == tower) {
            return InteractionResult.SUCCESS;
        }

        UUID uuid = player.getUUID();
        int slot = roster.firstFreePusherSlot();
        if (slot < 0) {
            player.displayClientMessage(Component.translatable("siege.tower.no_pusher_room"), true);
            return InteractionResult.SUCCESS;
        }

        roster.assignPusher(uuid, slot);
        if (!player.startRiding(tower, true)) {
            roster.removePusher(uuid);
            return InteractionResult.PASS;
        }
        return InteractionResult.SUCCESS;
    }

    public boolean canAddOperator(Entity entity) {
        UUID uuid = entity.getUUID();
        if (roster.hasPusher(uuid) || (!(entity instanceof Player) && roster.hasSeat(uuid))) {
            return true;
        }
        if (uuid.equals(pendingDriver)) {
            return roster.driverSlotAvailable(uuid);
        }
        if (entity instanceof Player || !(entity instanceof LivingEntity)) {
            return false;
        }
        if (canDrive.test(entity) && roster.driverSlotAvailable(uuid)) {
            return true;
        }
        return roster.firstFreePusherSlot() >= 0 || roster.firstFreeInteriorSeat() != null;
    }

    public void passengerAdded(Entity passenger) {
        if (tower.level().isClientSide || passenger instanceof Player || SiegeTowerEntity.isDraftMount(passenger)
                || !(passenger instanceof LivingEntity living)) {
            return;
        }

        UUID uuid = passenger.getUUID();
        if (roster.hasPusher(uuid) || roster.hasSeat(uuid)) {
            roster.synchronize();
            return;
        }
        if (canDrive.test(passenger) && roster.driverSlotAvailable(uuid)) {
            roster.assignDriver(uuid);
            tower.setOperator(living);
            return;
        }

        int pusherSlot = roster.firstFreePusherSlot();
        if (pusherSlot >= 0) {
            roster.assignPusher(uuid, pusherSlot);
            return;
        }

        Seat seat = roster.firstFreeInteriorSeat();
        if (seat != null) {
            roster.assignSeat(uuid, seat.floor(), seat.slot());
        }
    }

    public boolean reserveDriver(LivingEntity passenger) {
        if (tower.isTowed() || !canDrive.test(passenger)
                || !roster.driverSlotAvailable(passenger.getUUID())) {
            return false;
        }
        roster.assignDriver(passenger.getUUID());
        if (passenger.getVehicle() == tower) tower.setOperator(passenger);
        return true;
    }

    public boolean reservePusher(LivingEntity passenger) {
        if (tower.isTowed()) {
            return false;
        }
        if (passenger.getVehicle() == tower && roster.pusherSlot(passenger) != null) {
            return true;
        }
        if (roster.isDriver(passenger)) {
            return false;
        }
        UUID uuid = passenger.getUUID();
        if (roster.hasPusher(uuid)) {
            return true;
        }
        int slot = roster.firstFreePusherSlot();
        if (slot < 0) {
            return false;
        }
        roster.assignPusher(uuid, slot);
        return true;
    }

    public boolean reserveInteriorSeat(LivingEntity passenger) {
        if (passenger instanceof Player) {
            return false;
        }
        if (passenger.getVehicle() == tower && roster.seat(passenger) != null) {
            return true;
        }
        if (roster.isDriver(passenger)) {
            return false;
        }
        UUID uuid = passenger.getUUID();
        if (roster.hasSeat(uuid)) {
            return true;
        }
        Seat seat = roster.firstFreeInteriorSeat();
        if (seat == null) {
            return false;
        }
        roster.assignSeat(uuid, seat.floor(), seat.slot());
        return true;
    }

    public void cancelReservation(Entity passenger) {
        if (passenger.getVehicle() != tower) {
            if (roster.isDriver(passenger)) roster.clearDriver();
            roster.clearReservation(passenger.getUUID());
        }
    }

    public boolean prepareForSecondFloorExit(LivingEntity passenger) {
        if (passenger.getVehicle() != tower || roster.isDriver(passenger)) {
            return false;
        }

        Seat current = roster.serverSeat(passenger);
        if (current == null) {
            return false;
        }
        if (current.floor() == TowerPassengerLayout.FLOOR_TWO) {
            return true;
        }

        int slot = roster.firstFreeSlot(TowerPassengerLayout.FLOOR_TWO);
        if (slot < 0) {
            return false;
        }
        roster.assignSeat(passenger.getUUID(), TowerPassengerLayout.FLOOR_TWO, slot);
        return true;
    }

    public boolean prepareForGroundExit(LivingEntity passenger) {
        if (passenger.getVehicle() != tower) {
            return false;
        }

        Seat current = roster.serverSeat(passenger);
        if (current == null) {
            return true;
        }
        if (current.floor() == TowerPassengerLayout.FLOOR_ONE) {
            return true;
        }

        // A passenger can move down a floor and still need another tick to reach the exit.
        for (int floor = current.floor() - 1; floor >= TowerPassengerLayout.FLOOR_ONE; floor--) {
            int slot = roster.firstFreeSlot(floor);
            if (slot >= 0) {
                roster.assignSeat(passenger.getUUID(), floor, slot);
                return floor == TowerPassengerLayout.FLOOR_ONE;
            }
        }
        return false;
    }

    public void passengerRemoved(Entity passenger) {
        UUID uuid = passenger.getUUID();
        if (roster.isDriver(passenger)) {
            roster.clearDriver();
        }
        if (roster.hasPusher(uuid)) {
            roster.removePusher(uuid);
        }
        if (!tower.level().isClientSide && roster.serverSeat(uuid) != null) {
            roster.removeSeat(uuid);
        }
    }
}
