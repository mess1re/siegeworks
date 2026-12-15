package me.mss1r.siegeworks.integration.recruits;

import com.talhanation.recruits.Main;
import com.talhanation.recruits.config.RecruitsServerConfig;
import com.talhanation.recruits.FactionEvents;
import com.talhanation.recruits.entities.AbstractRecruitEntity;
import com.talhanation.recruits.world.RecruitsDiplomacyManager;
import com.talhanation.recruits.entities.SiegeEngineerEntity;
import me.mss1r.siegeworks.Siegeworks;
import me.mss1r.siegeworks.api.SiegeAllianceRegistry;
import me.mss1r.siegeworks.api.SiegeAmmunitionControl;
import me.mss1r.siegeworks.api.SiegeAmmunitionMode;
import me.mss1r.siegeworks.api.SiegeArtilleryControl;
import me.mss1r.siegeworks.api.SiegeMeleeControl;
import me.mss1r.siegeworks.api.SiegeOperatorRegistry;
import me.mss1r.siegeworks.api.SiegePlayerAttributionRegistry;
import me.mss1r.siegeworks.config.SiegeworksServerConfig;
import me.mss1r.siegeworks.platform.MinecraftVersionCompat;
import me.mss1r.siegeworks.registry.SiegeworksEntities;
import me.mss1r.siegeworks.entity.siege.BatteringRamEntity;
import me.mss1r.siegeworks.entity.siege.MantletEntity;
import me.mss1r.siegeworks.entity.siege.SiegeLadderEntity;
import me.mss1r.siegeworks.entity.base.AbstractSiegeEntity;
import me.mss1r.siegeworks.entity.siege.SiegeTowerEntity;
import me.mss1r.siegeworks.gameplay.ownership.SiegeAccess;
import me.mss1r.siegeworks.integration.recruits.network.RecruitsSiegeCommandC2SPayload;
import me.mss1r.siegeworks.integration.recruits.network.RecruitsNetworking;
import me.mss1r.siegeworks.integration.recruits.network.RecruitsTowerCrewC2SPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

public final class RecruitsCompat {
    // Map orders use the RTS radius. This one matches the Recruits command screen.
    static final double COMMAND_RANGE = 200.0D;
    private static final double COMMAND_RANGE_SQR = COMMAND_RANGE * COMMAND_RANGE;
    private static final ResourceLocation OPERATOR_TYPE = MinecraftVersionCompat.id(Siegeworks.MOD_ID, "recruits");

    private RecruitsCompat() {
    }

    public static void register() {
        RecruitsNetworking.register();
        SiegeOperatorRegistry.register(OPERATOR_TYPE, entity -> entity instanceof SiegeEngineerEntity);
        SiegePlayerAttributionRegistry.register(OPERATOR_TYPE, entity ->
                entity instanceof AbstractRecruitEntity recruit ? recruit.getOwnerUUID() : null);
        SiegeAllianceRegistry.register(OPERATOR_TYPE, RecruitsCompat::alliedFactions);
    }

    public static void clientSetup() { RecruitsSiegeCommandCategory.register(); }

    public static void handleSiegeCommand(ServerPlayer player, int action, List<UUID> groupIds, BlockPos targetPos,
                                          int targetEntityId, ResourceLocation siegeTypeId) {
        RecruitsDebug.commandReceived(player, "siege", action, groupIds.size(), targetPos, targetEntityId);
        if (groupIds.isEmpty()) {
            return;
        }
        new RecruitGroupOrders(player, groupIds).execute(action, targetPos, targetEntityId, siegeTypeId);
    }

    /** Whether a recruit operates, rides, pushes or tows a machine of the selected type. */
    static boolean matchesSelectedMachine(AbstractRecruitEntity recruit, ResourceLocation siegeTypeId) {
        if (siegeTypeId == null) {
            return true;
        }
        if (recruit instanceof SiegeEngineerEntity engineer && matchesSiegeType(workedMachine(engineer), siegeTypeId)) {
            return true;
        }
        Entity vehicle = recruit.getVehicle() instanceof AbstractHorse mount ? mount.getVehicle() : recruit.getVehicle();
        return vehicle instanceof AbstractSiegeEntity siege && matchesSiegeType(siege, siegeTypeId);
    }

    static boolean matchesSiegeType(AbstractSiegeEntity siege, ResourceLocation siegeTypeId) {
        return siegeTypeId == null || siege != null
                && siegeTypeId.equals(BuiltInRegistries.ENTITY_TYPE.getKey(siege.getType()));
    }

    public static void handleFireZoneCommand(ServerPlayer player, List<UUID> groupIds,
                                             BlockPos requestedCenter, int requestedRadius) {
        RecruitsDebug.commandReceived(player, "fire zone", -1, groupIds.size(), null, -1);
        if (groupIds.isEmpty() || requestedCenter == null) {
            return;
        }
        new RecruitGroupOrders(player, groupIds).fireZone(requestedCenter, requestedRadius);
    }

    public static int applyFireZone(ServerPlayer player, BlockPos center, int requestedRadius,
                             Predicate<AbstractRecruitEntity> chosen) {
        return applyFireZone(player, center, requestedRadius, requestedRadius, false, chosen);
    }

    public static int applyFireZone(ServerPlayer player, BlockPos center, int requestedRadiusX,
                                    int requestedRadiusZ, boolean rectangular,
                                    Predicate<AbstractRecruitEntity> chosen) {
        return applyFireZone(center, requestedRadiusX, requestedRadiusZ, rectangular,
                player.serverLevel().getEntitiesOfClass(AbstractRecruitEntity.class,
                        player.getBoundingBox().inflate(COMMAND_RANGE), chosen::test));
    }

    /** Assigns a fire zone to the recruits operating artillery engines. */
    public static int applyFireZone(BlockPos center, int requestedRadiusX, int requestedRadiusZ,
                                    boolean rectangular, List<AbstractRecruitEntity> recruits) {
        int limit = SiegeworksServerConfig.getRecruitFireZoneMaxRadius();
        int radiusX = Mth.clamp(requestedRadiusX, 1, limit);
        int radiusZ = Mth.clamp(requestedRadiusZ, 1, limit);
        int applied = 0;
        for (AbstractRecruitEntity recruit : recruits) {
            if (!(recruit instanceof SiegeEngineerEntity engineer)) {
                continue;
            }
            AbstractSiegeEntity siege = workedMachine(engineer);
            if (siege == null || !siege.isOperator(engineer)
                    || !(siege instanceof SiegeArtilleryControl)) {
                continue;
            }

            engineer.setStrategicFirePos(center);
            RecruitsFireZone.set(engineer, center, radiusX, radiusZ, rectangular);
            engineer.setShouldStrategicFire(true);
            engineer.setShouldRanged(true);
            applied++;
        }
        return applied;
    }

    public static int clearFireZone(ServerPlayer player,
                                    Predicate<AbstractRecruitEntity> chosen) {
        return clearFireZone(player.serverLevel().getEntitiesOfClass(AbstractRecruitEntity.class,
                player.getBoundingBox().inflate(COMMAND_RANGE), chosen::test));
    }

    public static int clearFireZone(List<AbstractRecruitEntity> recruits) {
        int cleared = 0;
        for (AbstractRecruitEntity recruit : recruits) {
            if (!(recruit instanceof SiegeEngineerEntity engineer)) continue;
            RecruitsFireZone.clear(engineer);
            engineer.setShouldStrategicFire(false);
            cleared++;
        }
        return cleared;
    }

    public static boolean commandable(ServerPlayer player, AbstractRecruitEntity recruit) {
        return recruit.getGroup() != null
                && recruit.isEffectedByCommand(player.getUUID(), recruit.getGroup());
    }

    public static List<AbstractRecruitEntity> commandRangeRecruits(ServerPlayer player) {
        return player.serverLevel().getEntitiesOfClass(
                AbstractRecruitEntity.class, player.getBoundingBox().inflate(COMMAND_RANGE));
    }

    public enum MaintenanceRefusal {
        NONE(null),
        NOBODY("message.siegeworks.recruits.maintenance_requires_engineer"),
        NO_HAND("message.siegeworks.recruits.maintenance_requires_hammer"),
        OCCUPIED("message.siegeworks.recruits.maintenance_requires_empty"),
        REFUSED("message.siegeworks.recruits.maintenance_refused"),
        FOREIGN("message.siegeworks.access.denied");

        private final String key;

        MaintenanceRefusal(String key) {
            this.key = key;
        }

        public Component message() {
            return key == null ? Component.empty() : Component.translatable(key);
        }
    }

    public static MaintenanceRefusal assignMaintenance(ServerPlayer player, AbstractSiegeEntity siege,
                                                       boolean dismantle,
                                                       Predicate<AbstractRecruitEntity> chosen,
                                                       boolean dryRun) {
        return assignMaintenance(player, siege, dismantle, chosen, dryRun, null);
    }

    public static MaintenanceRefusal assignMaintenance(ServerPlayer player, AbstractSiegeEntity siege,
                                                       boolean dismantle,
                                                       Predicate<AbstractRecruitEntity> chosen,
                                                       boolean dryRun,
                                                       List<AbstractRecruitEntity> nearbyRecruits) {
        MaintenanceTask.Action action = dismantle
                ? MaintenanceTask.Action.DISMANTLE
                : MaintenanceTask.Action.REPAIR;
        if (!SiegeAccess.allows(player, siege, dismantle ? SiegeAccess.Action.DISMANTLE : SiegeAccess.Action.REPAIR)) {
            return MaintenanceRefusal.FOREIGN;
        }
        if (nearbyRecruits == null) {
            nearbyRecruits = commandRangeRecruits(player);
        }

        SiegeEngineerEntity engineer = RecruitWork.findEngineer(nearbyRecruits, chosen, siege.position(), siege);
        if (engineer == null) return MaintenanceRefusal.NOBODY;
        if (RecruitWork.hammerSlot(engineer) < 0) return MaintenanceRefusal.NO_HAND;
        if (dismantle && siege.getPassengers().stream().anyMatch(passenger -> passenger != engineer)) {
            return MaintenanceRefusal.OCCUPIED;
        }
        return MaintenanceTask.assign(engineer, siege, action, dryRun)
                ? MaintenanceRefusal.NONE : MaintenanceRefusal.REFUSED;
    }

    public static boolean assignLadderPlacement(ServerPlayer player, BlockPos targetPos, float yaw,
                                                Predicate<AbstractRecruitEntity> chosen,
                                                boolean dryRun) {
        Component refusal = LadderTransportTask.place(player, targetPos, yaw, chosen, dryRun);
        if (!dryRun && refusal != null) player.displayClientMessage(refusal, true);
        return refusal == null;
    }

    public static List<AbstractRecruitEntity> ladderCarriers(ServerPlayer player, double radius) {
        return player.serverLevel().getEntitiesOfClass(AbstractRecruitEntity.class,
                player.getBoundingBox().inflate(radius),
                recruit -> commandable(player, recruit)
                        && LadderTransportTask.hasLadderItem(recruit));
    }

    public static boolean carriesLadder(AbstractRecruitEntity recruit) {
        return LadderTransportTask.hasLadderItem(recruit);
    }

    public static void handleTowerCrewCommand(ServerPlayer player, int action, int towerEntityId,
                                               List<UUID> groupIds) {
        RecruitsDebug.commandReceived(player, "tower crew", action, groupIds.size(), null, towerEntityId);
        if (!groupIds.isEmpty()) new RecruitGroupOrders(player, groupIds).towerCrew(action, towerEntityId);
    }

    public enum TowerOrder {
        BOARD, UNLOAD, RETURN;

        @Nullable
        static TowerOrder fromAction(int action) {
            return switch (action) {
                case RecruitsTowerCrewC2SPayload.ACTION_BOARD -> BOARD;
                case RecruitsTowerCrewC2SPayload.ACTION_UNLOAD -> UNLOAD;
                case RecruitsTowerCrewC2SPayload.ACTION_RETURN -> RETURN;
                default -> null;
            };
        }
    }

    public static int applyTowerCrew(ServerPlayer player, SiegeTowerEntity tower, int action,
                                     Predicate<AbstractRecruitEntity> chosen) {
        TowerOrder order = TowerOrder.fromAction(action);
        return order == null ? 0 : applyTowerCrew(player, tower, order, chosen);
    }

    public static int applyTowerCrew(ServerPlayer player, SiegeTowerEntity tower, TowerOrder order,
                                     Predicate<AbstractRecruitEntity> chosen) {
        if (order != TowerOrder.BOARD && !lowerTowerBridge(player, tower)) return 0;
        return switch (order) {
            case BOARD -> boardTower(tower, nearTower(player, tower, chosen), false);
            case UNLOAD -> unloadTowerPassengers(player, tower, chosen);
            case RETURN -> returnTowerCrew(tower, nearTower(player, tower, chosen));
        };
    }

    private static int returnTowerCrew(SiegeTowerEntity tower, List<AbstractRecruitEntity> recruits) {
        int returned = 0;
        boolean driverAssigned = tower.hasActiveDriver();
        for (AbstractRecruitEntity recruit : recruits) {
            if (!tower.getUUID().equals(recruit.getMountUUID())
                    || recruit.isPassenger() && recruit.getVehicle() != tower) {
                RecruitsDebug.tower(recruit, "skipped by the return command");
                continue;
            }
            RecruitsDebug.tower(recruit, "accepted by the return command");
            if (recruit.getVehicle() == tower) {
                returned++;
                continue;
            }
            if (recruit instanceof SiegeEngineerEntity && !driverAssigned && !tower.isTowed()
                    && tower.reserveDriver(recruit)) {
                RecruitsSiegeTraversal.requestBoarding(recruit, tower);
                driverAssigned = true;
                returned++;
                continue;
            }
            if (RecruitsSiegeTraversal.requestTowerReturn(recruit, tower)) {
                returned++;
            }
        }
        return returned;
    }

    public static int crewTower(ServerPlayer player, SiegeTowerEntity tower,
                                Predicate<AbstractRecruitEntity> chosen) {
        return boardTower(tower, nearTower(player, tower, chosen), true);
    }

    // "Crew machine" also fills the draft team. "Board" only assigns places on the tower.
    private static int boardTower(SiegeTowerEntity tower, List<AbstractRecruitEntity> recruits, boolean includeMounts) {
        boolean driverAssigned = tower.hasActiveDriver();
        Set<UUID> taken = includeMounts ? new HashSet<>() : Set.of();
        int placed = 0;
        for (AbstractRecruitEntity recruit : recruits) {
            if (recruit.isPassenger() && recruit.getVehicle() != tower) {
                continue;
            }
            if (recruit instanceof SiegeEngineerEntity engineer && tower.isOperator(engineer)) {
                driverAssigned = true;
                placed++;
                continue;
            }

            if (recruit instanceof SiegeEngineerEntity && !driverAssigned && (includeMounts || !tower.isTowed())) {
                AbstractHorse lead = includeMounts ? freeLeadMount(tower, taken) : null;
                if (lead != null) {
                    taken.add(lead.getUUID());
                    sendToMount(recruit, lead);
                } else if (tower.isTowed()) {
                    continue;
                } else {
                    if (!tower.reserveDriver(recruit)) continue;
                    if (recruit.getVehicle() != tower) RecruitsSiegeTraversal.requestBoarding(recruit, tower);
                }
                driverAssigned = true;
                placed++;
                continue;
            }

            AbstractHorse mount = includeMounts ? freeDraftMount(tower, taken) : null;
            if (mount != null) {
                taken.add(mount.getUUID());
                sendToMount(recruit, mount);
                placed++;
                continue;
            }

            boolean placedHere = tower.isTowed()
                    ? tower.reserveInteriorSeat(recruit)
                    : tower.reservePusher(recruit) || tower.reserveInteriorSeat(recruit);
            if (!placedHere) {
                if (includeMounts && tower.isTowed() && recruit.getVehicle() == tower && tower.isPusher(recruit)) {
                    recruit.stopRiding();
                    recruit.dismount = 180;
                }
                continue;
            }
            if (recruit.getVehicle() != tower) {
                RecruitsSiegeTraversal.requestBoarding(recruit, tower);
            }
            placed++;
        }
        return placed;
    }

    public static boolean leaveEngine(ServerPlayer player, AbstractRecruitEntity recruit) {
        if (RecruitsSiegeTraversal.cancelBoarding(recruit)
                || RecruitsSiegeTraversal.cancelTowerReturn(recruit)
                || RecruitWork.cancel(recruit)) {
            return true;
        }
        if (recruit.getVehicle() instanceof BatteringRamEntity
                || recruit.getVehicle() instanceof SiegeTowerEntity tower && tower.isPusher(recruit)) {
            recruit.stopRiding();
            recruit.dismount = 180;
            return true;
        }
        if (recruit.getVehicle() instanceof AbstractHorse mount
                && mount.getVehicle() instanceof AbstractSiegeEntity) {
            recruit.stopRiding();
            recruit.shouldMount(false, null);
            recruit.dismount = 180;
            return true;
        }
        if (recruit.getVehicle() instanceof SiegeTowerEntity tower && tower.isInteriorPassenger(recruit)) {
            return RecruitsSiegeTraversal.requestTransportExit(recruit, false);
        }
        if (!recruit.isPassenger() && recruit.getMountUUID() != null
                && player.serverLevel().getEntity(recruit.getMountUUID()) instanceof SiegeTowerEntity tower) {
            tower.cancelBoardingReservation(recruit);
            recruit.shouldMount(false, null);
            recruit.dismount = 180;
            return true;
        }
        if (recruit instanceof SiegeEngineerEntity engineer
                && engineer.getVehicle() instanceof AbstractSiegeEntity siege
                && siege.isOperator(engineer)) {
            engineer.stopRiding();
            engineer.dismount = 180;
            return true;
        }
        return false;
    }

    public static int leaveMachine(ServerPlayer player, AbstractSiegeEntity siege, boolean dryRun) {
        List<AbstractRecruitEntity> candidates = new ArrayList<>();
        for (Entity passenger : siege.getPassengers()) {
            if (passenger instanceof AbstractRecruitEntity recruit && commandable(player, recruit)) {
                candidates.add(recruit);
            }
        }
        for (AbstractRecruitEntity recruit : player.serverLevel().getEntitiesOfClass(
                AbstractRecruitEntity.class, siege.getBoundingBox().inflate(COMMAND_RANGE),
                recruit -> !recruit.isPassenger() && commandable(player, recruit)
                        && (RecruitsSiegeTraversal.isBoardingOn(recruit, siege)
                                || siege.getUUID().equals(recruit.getMountUUID())))) {
            candidates.add(recruit);
        }

        candidates.addAll(draftRiders(player, siege));

        int applied = 0;
        for (AbstractRecruitEntity recruit : candidates) {
            if (dryRun) {
                applied++;
                continue;
            }
            boolean left = leaveEngine(player, recruit);
            RecruitsDebug.tower(recruit, left ? "told to leave the machine" : "had nothing to leave");
            if (left) {
                applied++;
            }
        }
        return applied;
    }

    public static boolean setTowerBridge(ServerPlayer player, SiegeTowerEntity tower, Boolean override,
                                        boolean dryRun) {
        SiegeEngineerEntity engineer = commandedOperator(player, tower);
        if (engineer == null
                || !(engineer.siegeController instanceof SiegeworksRecruitController controller)) {
            return false;
        }
        if (!dryRun) {
            controller.setDeploymentOverride(override);
        }
        return true;
    }

    private static void sendToMount(AbstractRecruitEntity recruit, AbstractHorse mount) {
        if (recruit.getVehicle() == mount) {
            return;
        }
        if (recruit.isPassenger()) {
            recruit.stopRiding();
            recruit.dismount = 180;
        }
        RecruitsSiegeTraversal.cancelBoarding(recruit);
        recruit.setShouldMovePos(false);
        RecruitsWalkOrders.stop(recruit);
        recruit.shouldMount(true, mount.getUUID());
    }

    private static AbstractHorse freeDraftMount(AbstractSiegeEntity siege, Set<UUID> taken) {
        for (AbstractHorse mount : siege.getTowingMounts()) {
            if (mount.getPassengers().isEmpty() && !taken.contains(mount.getUUID())) {
                return mount;
            }
        }
        return null;
    }

    private static AbstractHorse freeLeadMount(AbstractSiegeEntity siege, Set<UUID> taken) {
        AbstractHorse lead = siege.getTowingMount();
        return lead != null && lead.getPassengers().isEmpty() && !taken.contains(lead.getUUID())
                ? lead
                : null;
    }

    private static List<AbstractRecruitEntity> nearTower(ServerPlayer player, SiegeTowerEntity tower,
                                                        Predicate<AbstractRecruitEntity> chosen) {
        List<AbstractRecruitEntity> recruits = player.serverLevel().getEntitiesOfClass(
                AbstractRecruitEntity.class, tower.getBoundingBox().inflate(COMMAND_RANGE),
                chosen::test);
        recruits.sort(Comparator
                .comparingInt((AbstractRecruitEntity recruit) -> recruit instanceof SiegeEngineerEntity ? 0 : 1)
                .thenComparingDouble(recruit -> recruit.distanceToSqr(tower)));
        return recruits;
    }

    public static int aboard(ServerPlayer player, SiegeTowerEntity tower, boolean interiorOnly) {
        return aboard(player, tower, interiorOnly, recruit -> commandable(player, recruit));
    }

    static int aboard(ServerPlayer player, SiegeTowerEntity tower, boolean interiorOnly,
                      Predicate<AbstractRecruitEntity> chosen) {
        int count = 0;
        for (Entity passenger : tower.getPassengers()) {
            if (passenger instanceof AbstractRecruitEntity recruit && chosen.test(recruit)
                    && (!interiorOnly || tower.isInteriorPassenger(recruit))) {
                count++;
            }
        }
        return count;
    }

    public static int aboardAny(ServerPlayer player, AbstractSiegeEntity siege) {
        int count = 0;
        for (Entity passenger : siege.getPassengers()) {
            if (passenger instanceof AbstractRecruitEntity recruit && commandable(player, recruit)) {
                count++;
            }
        }
        return count + draftRiders(player, siege).size();
    }

    private static List<AbstractRecruitEntity> draftRiders(ServerPlayer player, AbstractSiegeEntity siege) {
        List<AbstractRecruitEntity> riders = new ArrayList<>();
        for (Entity passenger : siege.getPassengers()) {
            if (!(passenger instanceof AbstractHorse mount)) {
                continue;
            }
            for (Entity rider : mount.getPassengers()) {
                if (rider instanceof AbstractRecruitEntity recruit && commandable(player, recruit)) {
                    riders.add(recruit);
                }
            }
        }
        return riders;
    }

    public static int awayFromTower(ServerPlayer player, SiegeTowerEntity tower) {
        return awayFromTower(player, tower, recruit -> commandable(player, recruit));
    }

    static int awayFromTower(ServerPlayer player, SiegeTowerEntity tower,
                             Predicate<AbstractRecruitEntity> chosen) {
        int count = 0;
        for (AbstractRecruitEntity recruit : nearTower(player, tower, chosen)) {
            if (recruit.getVehicle() != tower && tower.getUUID().equals(recruit.getMountUUID())) {
                count++;
            }
        }
        return count;
    }

    public static boolean driveMachine(ServerPlayer player, AbstractSiegeEntity siege, BlockPos target,
                                       boolean dryRun) {
        SiegeEngineerEntity operator = commandedOperator(player, siege);
        if (operator == null && freeEngineerFor(player, siege) == null) {
            return false;
        }
        if (dryRun) {
            return true;
        }

        RecruitsDriveOrders.replace(siege, target, player);
        if (operator != null) {
            operator.setShouldMovePos(false);
            return true;
        }
        return board(player, siege);
    }

    public static boolean queueDrive(ServerPlayer player, AbstractSiegeEntity siege, BlockPos target,
                                     boolean dryRun) {
        SiegeEngineerEntity operator = commandedOperator(player, siege);
        if (operator == null && freeEngineerFor(player, siege) == null) {
            return false;
        }
        if (dryRun) {
            return true;
        }

        RecruitsDriveOrders.append(siege, target, player);
        return operator != null || board(player, siege);
    }

    private static boolean board(ServerPlayer player, AbstractSiegeEntity siege) {
        SiegeEngineerEntity driver = freeEngineerFor(player, siege);
        if (driver == null) {
            RecruitsDriveOrders.forget(siege);
            return false;
        }
        RecruitsSiegeTraversal.requestBoarding(driver, siege);
        return true;
    }

    static SiegeEngineerEntity operatorOf(AbstractSiegeEntity siege) {
        if (siege.getReinsHolder() instanceof SiegeEngineerEntity driver) {
            return driver;
        }
        for (Entity passenger : siege.getPassengers()) {
            if (passenger instanceof SiegeEngineerEntity engineer && siege.isOperator(engineer)) {
                return engineer;
            }
        }
        return null;
    }

    static SiegeEngineerEntity commandedOperator(ServerPlayer player, AbstractSiegeEntity siege) {
        SiegeEngineerEntity engineer = operatorOf(siege);
        return engineer != null && commandable(player, engineer) ? engineer : null;
    }

    static void sendWhereToGo(SiegeEngineerEntity engineer, BlockPos target) {
        if (engineer.siegeController instanceof SiegeworksRecruitController controller) {
            controller.setDeploymentOverride(null);
        }
        engineer.setFollowState(0);
        engineer.setMovePos(target.immutable());
        engineer.setShouldMovePos(true);
    }

    private static SiegeEngineerEntity freeEngineerFor(ServerPlayer player, AbstractSiegeEntity siege) {
        return player.serverLevel().getEntitiesOfClass(SiegeEngineerEntity.class,
                        siege.getBoundingBox().inflate(COMMAND_RANGE),
                        engineer -> !engineer.isPassenger()
                                && commandable(player, engineer)
                                && !RecruitWork.busy(engineer))
                .stream()
                .min(Comparator.comparingDouble(engineer -> engineer.distanceToSqr(siege)))
                .orElse(null);
    }

    public static List<BlockPos> routeOf(AbstractSiegeEntity siege, UUID commander) {
        List<BlockPos> march = RecruitsDriveOrders.route(siege, commander);
        if (!march.isEmpty()) {
            return march;
        }

        SiegeEngineerEntity engineer = operatorOf(siege);
        return engineer != null && engineer.isEffectedByCommand(commander)
                && engineer.getShouldMovePos() && engineer.getMovePos() != null
                ? List.of(engineer.getMovePos())
                : List.of();
    }

    public static boolean assignLadderPickup(ServerPlayer player, SiegeLadderEntity ladder,
                                             Predicate<AbstractRecruitEntity> chosen,
                                             boolean dryRun) {
        return LadderTransportTask.pickup(player, ladder, chosen, dryRun);
    }

    public static boolean drivable(AbstractSiegeEntity siege) {
        return me.mss1r.siegeworks.config.SiegeworksServerConfig
                .getMovementSpeed(siege.getType(), false) > 0.0D;
    }

    public static int crewMachine(ServerPlayer player, AbstractSiegeEntity siege,
                                  Predicate<AbstractRecruitEntity> chosen) {
        if (!SiegeAccess.allows(player, siege, SiegeAccess.Action.USE) && siege.captureRefusal(player) != null) {
            return 0;
        }
        if (siege instanceof SiegeTowerEntity tower) {
            return crewTower(player, tower, chosen);
        }

        List<AbstractRecruitEntity> recruits = player.serverLevel().getEntitiesOfClass(
                AbstractRecruitEntity.class, siege.getBoundingBox().inflate(COMMAND_RANGE),
                chosen::test);
        recruits.sort(Comparator
                .comparingInt((AbstractRecruitEntity recruit) -> recruit instanceof SiegeEngineerEntity ? 0 : 1)
                .thenComparingDouble(recruit -> recruit.distanceToSqr(siege)));

        Set<UUID> taken = new HashSet<>();
        int sent = 0;
        int expected = siege.getPassengers().size();
        for (AbstractRecruitEntity recruit : recruits) {
            if (recruit.getVehicle() == siege) {
                sent++;
                continue;
            }

            if (siege.isTowed()) {
                AbstractHorse mount = recruit instanceof SiegeEngineerEntity
                        ? firstNonNull(freeLeadMount(siege, taken), freeDraftMount(siege, taken))
                        : freeDraftMount(siege, taken);
                if (mount == null) {
                    continue;
                }
                taken.add(mount.getUUID());
                sendToMount(recruit, mount);
                sent++;
                continue;
            }

            if (recruit.isPassenger() || !siege.canAddPassenger(recruit)
                    || expected >= siege.crewCapacity()) {
                continue;
            }
            if (RecruitsSiegeTraversal.requestBoarding(recruit, siege)) {
                expected++;
                sent++;
            }
        }
        return sent;
    }

    static AbstractSiegeEntity workedMachine(SiegeEngineerEntity engineer) {
        if (engineer.getVehicle() instanceof AbstractSiegeEntity direct) {
            return direct;
        }
        return engineer.getVehicle() != null
                && engineer.getVehicle().getVehicle() instanceof AbstractSiegeEntity towed
                ? towed
                : null;
    }

    public static boolean takesCrew(AbstractSiegeEntity siege) {
        return siege.crewCapacity() > 0;
    }

    private static AbstractHorse firstNonNull(AbstractHorse first, AbstractHorse second) {
        return first != null ? first : second;
    }

    public static boolean setMantletFlap(ServerPlayer player, AbstractSiegeEntity siege, boolean open,
                                         boolean dryRun) {
        if (!(siege instanceof MantletEntity mantlet) || !commands(player, siege)
                || commandedOperator(player, siege) == null) {
            return false;
        }
        if (!dryRun) {
            mantlet.orderFlap(open);
        }
        return true;
    }

    public static boolean commands(ServerPlayer player, AbstractSiegeEntity siege) {
        return SiegeAccess.allows(player, siege, SiegeAccess.Action.USE);
    }

    private static boolean alliedFactions(String firstTeam, String secondTeam) {
        RecruitsDiplomacyManager diplomacy = FactionEvents.recruitsDiplomacyManager;
        return diplomacy != null
                && diplomacy.getRelation(firstTeam, secondTeam) == RecruitsDiplomacyManager.DiplomacyStatus.ALLY;
    }

    public static UUID commanderOf(AbstractSiegeEntity siege) {
        return siege.getOwnerUuid();
    }

    public static boolean withinCommandRange(ServerPlayer player, AbstractSiegeEntity siege) {
        return player.distanceToSqr(siege) <= COMMAND_RANGE_SQR;
    }

    public static SiegeAmmunitionMode ammunitionSetting(AbstractSiegeEntity siege) {
        return siege instanceof SiegeAmmunitionControl ammunition
                ? ammunition.getAutomatedAmmunitionMode()
                : null;
    }

    public static Boolean firesAtWill(ServerPlayer player, AbstractSiegeEntity siege) {
        SiegeEngineerEntity engineer = commandedOperator(player, siege);
        return engineer == null ? null : engineer.getShouldRanged();
    }

    public static Boolean towerBridgeSetting(ServerPlayer player, SiegeTowerEntity tower) {
        SiegeEngineerEntity engineer = commandedOperator(player, tower);
        return engineer != null
                && engineer.siegeController instanceof SiegeworksRecruitController controller
                ? controller.getDeploymentOverride()
                : null;
    }

    public static boolean flapOpen(AbstractSiegeEntity siege) {
        return siege instanceof MantletEntity mantlet && mantlet.isFlapOpen();
    }

    public static boolean haltMachine(ServerPlayer player, AbstractSiegeEntity siege, boolean dryRun) {
        boolean ownMarch = RecruitsDriveOrders.any(siege, player.getUUID());
        boolean anything = ownMarch;
        SiegeEngineerEntity driver = commandedOperator(player, siege);
        if (driver != null) {
            anything = true;
            if (!dryRun) {
                driver.setShouldMovePos(false);
                driver.clearMovePos();
                holdFire(driver, siege);
            }
        }
        if (!dryRun && ownMarch) {
            RecruitsDriveOrders.forget(siege, player.getUUID());
        }
        return anything;
    }

    public static boolean shoots(AbstractSiegeEntity siege) {
        return siege instanceof SiegeArtilleryControl;
    }

    public static boolean rams(AbstractSiegeEntity siege) {
        return siege instanceof SiegeMeleeControl;
    }

    public static boolean choosesAmmunition(AbstractSiegeEntity siege, SiegeAmmunitionMode mode) {
        return siege instanceof SiegeAmmunitionControl ammunition
                && ammunition.supportsAmmunitionMode(mode);
    }

    public enum FireOrder {
        POSITION, HOLD, AT_WILL;

        @Nullable
        static FireOrder fromAction(int action) {
            return switch (action) {
                case RecruitsSiegeCommandC2SPayload.ACTION_FIRE_POSITION -> POSITION;
                case RecruitsSiegeCommandC2SPayload.ACTION_HOLD_FIRE -> HOLD;
                case RecruitsSiegeCommandC2SPayload.ACTION_FIRE_AT_WILL -> AT_WILL;
                default -> null;
            };
        }

        boolean accepts(@Nullable BlockPos target) {
            return this != POSITION || target != null;
        }
    }

    public static boolean applyFireOrder(ServerPlayer player, AbstractSiegeEntity siege, int action,
                                         @Nullable BlockPos target, boolean dryRun) {
        FireOrder order = FireOrder.fromAction(action);
        return order != null && applyFireOrder(player, siege, order, target, dryRun);
    }

    public static boolean applyFireOrder(ServerPlayer player, AbstractSiegeEntity siege, FireOrder order,
                                         @Nullable BlockPos target, boolean dryRun) {
        SiegeEngineerEntity engineer = commandedOperator(player, siege);
        return engineer != null && applyFireOrder(engineer, siege, order, target, dryRun);
    }

    public static boolean applyAmmunition(ServerPlayer player, AbstractSiegeEntity siege,
                                          SiegeAmmunitionMode mode, boolean dryRun) {
        if (!(siege instanceof SiegeAmmunitionControl ammunition)
                || !ammunition.supportsAmmunitionMode(mode)) {
            return false;
        }
        if (commandedOperator(player, siege) == null) {
            return false;
        }
        if (!dryRun) {
            ammunition.setAutomatedAmmunitionMode(mode);
        }
        return true;
    }

    public static int cancelWorkOn(ServerPlayer player, AbstractSiegeEntity siege, boolean dryRun) {
        int cancelled = 0;
        for (SiegeEngineerEntity engineer : player.serverLevel().getEntitiesOfClass(
                SiegeEngineerEntity.class, siege.getBoundingBox().inflate(COMMAND_RANGE),
                candidate -> commandable(player, candidate)
                        && MaintenanceTask.worksOn(candidate, siege))) {
            if (dryRun || MaintenanceTask.cancelTask(engineer)) {
                cancelled++;
            }
        }
        return cancelled;
    }

    public static boolean requestTransportExit(LivingEntity passenger) {
        return passenger instanceof AbstractRecruitEntity recruit
                && RecruitsSiegeTraversal.requestTransportExit(recruit);
    }

    private static int unloadTowerPassengers(ServerPlayer player, SiegeTowerEntity tower,
                                             Predicate<AbstractRecruitEntity> chosen) {
        List<AbstractRecruitEntity> passengers = tower.getPassengers().stream()
                .filter(AbstractRecruitEntity.class::isInstance)
                .map(AbstractRecruitEntity.class::cast)
                .filter(tower::isInteriorPassenger)
                .filter(chosen::test)
                .toList();
        if (passengers.isEmpty()) {
            return 0;
        }

        int applied = 0;
        for (AbstractRecruitEntity passenger : passengers) {
            if (RecruitsSiegeTraversal.requestTransportExit(passenger, true)) {
                applied++;
            }
        }
        if (applied > 0) {
            player.displayClientMessage(
                    Component.translatable("message.siegeworks.recruits.tower_unload_bridge"), true);
        }
        return applied;
    }

    /**
     * Whether a tower's bridge can be lowered for its crew: by the player or their driver at the levers, or it is
     * already resting on something walkable.
     */
    static boolean bridgeWithinReach(ServerPlayer player, SiegeTowerEntity tower) {
        SiegeEngineerEntity engineer = operatorOf(tower);
        return tower.isOperator(player)
                || engineer != null && engineer.isEffectedByCommand(player.getUUID())
                || tower.isBridgeOpen() && tower.bridgeLeadsSomewhere();
    }

    private static boolean lowerTowerBridge(ServerPlayer player, SiegeTowerEntity tower) {
        if (tower.isOperator(player)) {
            if (!tower.isDeployed()) {
                tower.setDeployed(player, true);
            }
            return tower.isDeployed();
        }
        SiegeEngineerEntity engineer = operatorOf(tower);
        if (engineer == null || !engineer.isEffectedByCommand(player.getUUID())) {
            return tower.isBridgeOpen() && tower.bridgeLeadsSomewhere();
        }
        if (engineer.siegeController instanceof SiegeworksRecruitController controller) {
            controller.requestTemporaryDeployment();
        } else if (!tower.isDeployed()) {
            tower.setDeployed(engineer, true);
        }
        return tower.isDeployed();
    }

    static boolean applyFireOrder(SiegeEngineerEntity engineer, AbstractSiegeEntity siege,
                                          FireOrder order, @Nullable BlockPos target, boolean dryRun) {
        if (!(siege instanceof SiegeArtilleryControl || siege instanceof SiegeMeleeControl)
                || !order.accepts(target)) return false;
        if (dryRun) return true;

        switch (order) {
            case POSITION -> {
                RecruitsFireZone.clear(engineer);
                engineer.setStrategicFirePos(target.immutable());
                engineer.setShouldStrategicFire(true);
                engineer.setShouldRanged(true);
            }
            case HOLD -> holdFire(engineer, siege);
            case AT_WILL -> {
                RecruitsFireZone.clear(engineer);
                engineer.setShouldStrategicFire(false);
                engineer.setShouldRanged(true);
            }
        }
        return true;
    }

    private static void holdFire(SiegeEngineerEntity engineer, AbstractSiegeEntity siege) {
        engineer.setShouldStrategicFire(false);
        engineer.setShouldRanged(false);
        engineer.setTarget(null);
        engineer.setFollowState(2);
        siege.cancelPrimaryAction(engineer);
        siege.clearOperatorInput(engineer);
    }

    static boolean isValidCommandTarget(ServerPlayer player, BlockPos targetPos) {
        return targetPos != null
                && player.distanceToSqr(Vec3.atCenterOf(targetPos)) <= COMMAND_RANGE_SQR
                && player.serverLevel().hasChunkAt(targetPos);
    }

    public static void loadComplete() {
        Main.isSiegeWeaponsLoaded = true;
        Main.isSiegeWeaponsCompatible = true;
    }

    public static void serverStarting() {
        RecruitsDriveOrders.clear();
        RecruitsSiegeTraversal.clear();
        RecruitsWalkOrders.clear();
        RecruitsDebug.clear();
        List<String> mountWhitelist = new ArrayList<>(RecruitsServerConfig.MountWhiteList.get());
        addMount(mountWhitelist, SiegeworksEntities.TOWER_CROSSBOW_ENTITY.getId());
        addMount(mountWhitelist, SiegeworksEntities.ARCBALLISTA_ENTITY.getId());
        addMount(mountWhitelist, SiegeworksEntities.SERPENTINE_ENTITY.getId());
        addMount(mountWhitelist, SiegeworksEntities.CULVERIN_ENTITY.getId());
        addMount(mountWhitelist, SiegeworksEntities.MONS_MEG_ENTITY.getId());
        addMount(mountWhitelist, SiegeworksEntities.ONAGER_ENTITY.getId());
        addMount(mountWhitelist, SiegeworksEntities.TREBUCHET_ENTITY.getId());
        addMount(mountWhitelist, SiegeworksEntities.MANTLET_ENTITY.getId());
        addMount(mountWhitelist, SiegeworksEntities.BATTERING_RAM_ENTITY.getId());
        addMount(mountWhitelist, SiegeworksEntities.SIEGE_TOWER_ENTITY.getId());
        addMount(mountWhitelist, SiegeworksEntities.HWACHA_ENTITY.getId());
        RecruitsServerConfig.MountWhiteList.set(mountWhitelist);
    }

    private static void addMount(List<String> mountWhitelist, ResourceLocation entityTypeId) {
        String id = entityTypeId.toString();
        if (!mountWhitelist.contains(id)) {
            mountWhitelist.add(id);
        }
    }

    public static void livingTick(Entity entity) {
        if (!(entity instanceof AbstractRecruitEntity recruit) || recruit.level().isClientSide()) {
            return;
        }

        if (LadderTransportTask.tick(recruit)) {
            RecruitsDebug.claimed(recruit, "ladder relocation");
            return;
        }
        RecruitsSiegeTraversal.tick(recruit);
        String routing = RecruitsSiegeTraversal.routeDescription(recruit);

        if (!(recruit instanceof SiegeEngineerEntity engineer)) {
            RecruitsDebug.claimed(recruit, routing);
            return;
        }

        if (RecruitsDriveOrders.tick(engineer)) {
            RecruitsDebug.claimed(engineer, "driving a machine along its march");
        }

        if (ConstructionTask.tick(engineer)) {
            RecruitsDebug.claimed(recruit, "construction");
            return;
        }
        if (MaintenanceTask.tick(engineer)) {
            RecruitsDebug.claimed(recruit, "maintenance");
            return;
        }
        RecruitsDebug.claimed(recruit, engineer.getVehicle() instanceof AbstractSiegeEntity
                ? "crewing an engine" : routing);

        AbstractSiegeEntity worked = workedMachine(engineer);
        if (worked != null && worked.isOperator(engineer)) {
            if (!(engineer.siegeController instanceof SiegeworksRecruitController controller)
                    || !controller.controls(worked)) {
                engineer.siegeController = new SiegeworksRecruitController(engineer, worked);
            }
        } else if (engineer.siegeController instanceof SiegeworksRecruitController controller) {
            controller.reset();
            engineer.siegeController = null;
        }
    }
}
