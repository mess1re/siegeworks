package me.mss1r.siegeworks.integration.recruits;

import com.talhanation.recruits.CommandEvents;
import com.talhanation.recruits.entities.AbstractRecruitEntity;
import com.talhanation.recruits.entities.SiegeEngineerEntity;
import me.mss1r.siegeworks.api.SiegeAmmunitionMode;
import me.mss1r.siegeworks.entity.base.AbstractSiegeEntity;
import me.mss1r.siegeworks.entity.siege.SiegeLadderEntity;
import me.mss1r.siegeworks.entity.siege.SiegeTowerEntity;
import me.mss1r.siegeworks.gameplay.ownership.SiegeAccess;
import me.mss1r.siegeworks.integration.recruits.RecruitsCompat.FireOrder;
import me.mss1r.siegeworks.integration.recruits.RecruitsCompat.MaintenanceRefusal;
import me.mss1r.siegeworks.integration.recruits.RecruitsCompat.TowerOrder;
import me.mss1r.siegeworks.registry.SiegeworksEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

import static me.mss1r.siegeworks.integration.recruits.network.RecruitsSiegeCommandC2SPayload.*;

final class RecruitGroupOrders implements Predicate<AbstractRecruitEntity> {
    private final ServerPlayer player;
    private final Set<UUID> groups;

    RecruitGroupOrders(ServerPlayer player, List<UUID> groupIds) {
        this.player = player;
        this.groups = new HashSet<>(groupIds);
    }

    @Override
    public boolean test(AbstractRecruitEntity recruit) {
        return groups.contains(recruit.getGroup()) && RecruitsCompat.commandable(player, recruit);
    }

    List<AbstractRecruitEntity> nearby() {
        return player.serverLevel().getEntitiesOfClass(AbstractRecruitEntity.class,
                player.getBoundingBox().inflate(RecruitsCompat.COMMAND_RANGE), this);
    }

    void execute(int action, BlockPos target, int entityId, ResourceLocation type) {
        switch (action) {
            case ACTION_CREW_MACHINE, ACTION_REPAIR, ACTION_DISMANTLE, ACTION_PICKUP_LADDER ->
                    orderAtMachine(action, entityId);
            case ACTION_BUILD -> {
                Component refusal = ConstructionTask.build(player, nearby(), target, false);
                if (refusal != null) player.displayClientMessage(refusal, true);
            }
            case ACTION_PLACE_LADDER -> {
                Component refusal = LadderTransportTask.place(player, target, player.getYRot(), this, false);
                if (refusal != null) player.displayClientMessage(refusal, true);
                else feedback(1);
            }
            case ACTION_RETURN_TOWER -> feedback(orderTowers(TowerOrder.RETURN));
            case ACTION_UNLOAD_TOWER -> {
                boolean towerSelected = type == null || type.equals(
                        BuiltInRegistries.ENTITY_TYPE.getKey(SiegeworksEntities.SIEGE_TOWER_ENTITY.get()));
                feedback(towerSelected ? orderTowers(TowerOrder.UNLOAD) : 0);
            }
            case ACTION_CANCEL_MAINTENANCE -> applyToGroup(RecruitWork::cancel);
            case ACTION_RETURN_TO_MOUNT -> applyToGroup(recruit -> {
                if (recruit.getMountUUID() == null) return false;
                CommandEvents.onMountButton(player.getUUID(), recruit, null, recruit.getGroup());
                return true;
            });
            case ACTION_LEAVE_ENGINE -> applyToGroup(recruit ->
                    RecruitsCompat.matchesSelectedMachine(recruit, type) && RecruitsCompat.leaveEngine(player, recruit));
            case ACTION_SET_SUPPLIES -> {
                if (!RecruitsSupplyInventory.canSetSupply(player, target)) {
                    feedback(0);
                    return;
                }
                applyToGroup(recruit -> {
                    if (!(recruit instanceof SiegeEngineerEntity engineer)) return false;
                    engineer.setUpkeepPos(target.immutable());
                    engineer.clearUpkeepEntity();
                    engineer.forcedUpkeep = false;
                    return true;
                });
            }
            default -> orderOperators(action, target, type);
        }
    }

    private void orderAtMachine(int action, int entityId) {
        if (!(player.serverLevel().getEntity(entityId) instanceof AbstractSiegeEntity siege)
                || siege.isRemoved() || !RecruitsCompat.withinCommandRange(player, siege)) {
            feedback(0);
            return;
        }

        switch (action) {
            case ACTION_CREW_MACHINE -> feedback(RecruitsCompat.crewMachine(player, siege, this));
            case ACTION_PICKUP_LADDER -> feedback(siege instanceof SiegeLadderEntity ladder
                    && RecruitsCompat.assignLadderPickup(player, ladder, this, false) ? 1 : 0);
            case ACTION_REPAIR, ACTION_DISMANTLE -> {
                MaintenanceRefusal refusal = RecruitsCompat.assignMaintenance(
                        player, siege, action == ACTION_DISMANTLE, this, false);
                if (refusal == MaintenanceRefusal.NONE) feedback(1);
                else player.displayClientMessage(refusal.message(), true);
            }
        }
    }

    private void applyToGroup(Predicate<AbstractRecruitEntity> order) {
        int applied = 0;
        for (AbstractRecruitEntity recruit : nearby()) {
            if (order.test(recruit)) applied++;
        }
        feedback(applied);
    }

    private void orderOperators(int action, BlockPos target, ResourceLocation type) {
        FireOrder fire = FireOrder.fromAction(action);
        SiegeAmmunitionMode mode = ammunitionModeForAction(action);
        BlockPos position = fire == FireOrder.POSITION && RecruitsCompat.isValidCommandTarget(player, target)
                ? target : null;
        applyToGroup(recruit -> {
            if (!(recruit instanceof SiegeEngineerEntity engineer)) return false;
            AbstractSiegeEntity siege = RecruitsCompat.workedMachine(engineer);
            if (siege == null || !siege.isOperator(engineer) || !RecruitsCompat.matchesSiegeType(siege, type)) {
                return false;
            }

            if (fire != null) return RecruitsCompat.applyFireOrder(engineer, siege, fire, position, false);
            if (mode != null) return RecruitsCompat.applyAmmunition(player, siege, mode, false);
            return switch (action) {
                case ACTION_FLAP_OPEN, ACTION_FLAP_CLOSE ->
                        RecruitsCompat.setMantletFlap(player, siege, action == ACTION_FLAP_OPEN, false);
                case ACTION_BRIDGE_LOWER, ACTION_BRIDGE_RAISE, ACTION_BRIDGE_AUTO ->
                        siege instanceof SiegeTowerEntity tower && RecruitsCompat.setTowerBridge(
                                player, tower, action == ACTION_BRIDGE_AUTO ? null : action == ACTION_BRIDGE_LOWER, false);
                default -> false;
            };
        });
    }

    private int orderTowers(TowerOrder order) {
        Set<SiegeTowerEntity> towers = new HashSet<>();
        for (AbstractRecruitEntity recruit : nearby()) {
            if (order == TowerOrder.RETURN) {
                if (recruit.getVehicle() == null && recruit.getMountUUID() != null
                        && player.serverLevel().getEntity(recruit.getMountUUID()) instanceof SiegeTowerEntity tower) {
                    towers.add(tower);
                }
            } else if (recruit.getVehicle() instanceof SiegeTowerEntity tower
                    && (tower.isInteriorPassenger(recruit)
                            || recruit instanceof SiegeEngineerEntity && tower.isOperator(recruit))) {
                towers.add(tower);
            }
        }

        // Unload applies to the whole tower, even when only the driver's group is selected.
        Predicate<AbstractRecruitEntity> passengers = order == TowerOrder.RETURN
                ? this : recruit -> RecruitsCompat.commandable(player, recruit);
        int applied = 0;
        for (SiegeTowerEntity tower : towers) {
            applied += RecruitsCompat.applyTowerCrew(player, tower, order, passengers);
        }
        return applied;
    }

    void towerCrew(int action, int towerEntityId) {
        if (!(player.serverLevel().getEntity(towerEntityId) instanceof SiegeTowerEntity tower)
                || !RecruitsCompat.withinCommandRange(player, tower)
                || !SiegeAccess.allows(player, tower, SiegeAccess.Action.USE)) {
            feedback(0);
            return;
        }
        feedback(RecruitsCompat.applyTowerCrew(player, tower, action, this));
    }

    void fireZone(BlockPos requestedCenter, int requestedRadius) {
        BlockPos sample = new BlockPos(requestedCenter.getX(), player.blockPosition().getY(), requestedCenter.getZ());
        if (!RecruitsCompat.isValidCommandTarget(player, sample)) {
            feedback(0);
            return;
        }

        int surfaceY = Math.max(player.serverLevel().getMinBuildHeight(),
                player.serverLevel().getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                        requestedCenter.getX(), requestedCenter.getZ()) - 1);
        BlockPos center = new BlockPos(requestedCenter.getX(), surfaceY, requestedCenter.getZ());

        feedback(RecruitsCompat.applyFireZone(player, center, requestedRadius, this));
    }

    private void feedback(int applied) {
        Component feedback = applied > 0
                ? Component.translatable("message.siegeworks.recruits.command_applied", applied)
                : Component.translatable("message.siegeworks.recruits.no_siege_engines");
        player.displayClientMessage(feedback, true);
    }

    private static SiegeAmmunitionMode ammunitionModeForAction(int action) {
        return switch (action) {
            case ACTION_AMMO_AUTO -> SiegeAmmunitionMode.AUTO;
            case ACTION_AMMO_STANDARD -> SiegeAmmunitionMode.STANDARD;
            case ACTION_AMMO_EXPLOSIVE -> SiegeAmmunitionMode.EXPLOSIVE;
            case ACTION_AMMO_INCENDIARY -> SiegeAmmunitionMode.INCENDIARY;
            default -> null;
        };
    }
}
