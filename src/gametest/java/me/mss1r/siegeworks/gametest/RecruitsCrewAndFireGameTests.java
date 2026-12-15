package me.mss1r.siegeworks.gametest;

import com.talhanation.recruits.CommandEvents;
import com.talhanation.recruits.entities.SiegeEngineerEntity;
import me.mss1r.axiomata.blueprint.registry.BlueprintItems;
import me.mss1r.siegeworks.entity.siege.SiegeTowerEntity;
import me.mss1r.siegeworks.integration.recruits.RecruitsCommandStates;
import me.mss1r.siegeworks.registry.SiegeworksItems;
import net.minecraft.world.item.ItemStack;
import me.mss1r.siegeworks.entity.siege.TowerCrossbowEntity;
import me.mss1r.siegeworks.integration.recruits.RecruitsCompat;
import me.mss1r.siegeworks.integration.recruits.SiegeworksRecruitController;
import me.mss1r.siegeworks.integration.recruits.network.RecruitsTowerCrewC2SPayload;
import me.mss1r.siegeworks.integration.recruits.network.RecruitsSiegeCommandC2SPayload;
import me.mss1r.siegeworks.registry.SiegeworksEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public final class RecruitsCrewAndFireGameTests {
    @GameTest(template = "empty")
    public static void ladderAndRepair(GameTestHelper helper) {
        BlockPos ground = new BlockPos(8, 1, 8);
        helper.setBlock(ground, Blocks.STONE);
        BlockPos target = helper.absolutePos(ground);
        Vec3 origin = Vec3.atCenterOf(target.above());
        ServerPlayer player = SiegeGameTestPlayers.create(helper.getLevel());
        player.setPos(origin);
        UUID group = UUID.randomUUID();
        SiegeEngineerEntity worker = engineer(helper, player, origin);
        worker.setGroupUUID(group);
        worker.setFollowState(1);
        worker.getInventory().setItem(0, new ItemStack(SiegeworksItems.SIEGE_LADDER_SPAWNER.get()));
        worker.getInventory().setItem(1, new ItemStack(BlueprintItems.CONSTRUCTION_HAMMER.get()));
        SiegeTowerEntity tower = SiegeworksEntities.SIEGE_TOWER_ENTITY.get().create(helper.getLevel());
        tower.setPos(origin.add(5, 0, 0));
        tower.claimOwnership(player.getUUID());
        helper.getLevel().addFreshEntity(tower);
        tower.setHealth(tower.getMaxHealth() / 2);
        try {
            var groups = List.of(group);
            var menu = RecruitsCommandStates.compute(player, groups, tower.getId(), target);
            helper.assertTrue(menu.allows("place_ladder") && menu.allows("target.repair"),
                    "Expected both jobs before assignment: " + menu.refusals());
            helper.assertTrue(!RecruitsCompat.assignLadderPlacement(player, target.above(), 0, r -> r == worker, true),
                    "Preview accepted midair placement");
            RecruitsCompat.handleSiegeCommand(player, RecruitsSiegeCommandC2SPayload.ACTION_PLACE_LADDER,
                    groups, target, -1, null);
            var busy = RecruitsCommandStates.compute(player, groups, tower.getId(), target);
            helper.assertTrue(busy.allows("cancel_work") && !busy.allows("target.repair"),
                    "Engineer carrying a ladder was offered a repair");
            helper.assertTrue(RecruitsCompat.assignMaintenance(player, tower, false, r -> r == worker, false)
                    == RecruitsCompat.MaintenanceRefusal.NOBODY, "Second job replaced the ladder order");
            RecruitsCompat.handleSiegeCommand(player, RecruitsSiegeCommandC2SPayload.ACTION_CANCEL_MAINTENANCE,
                    groups, null, -1, null);
            helper.assertTrue(worker.getFollowState() == 1, "Cancellation lost the follow order");
            helper.assertTrue(RecruitsCompat.assignMaintenance(player, tower, false, r -> r == worker, false)
                    == RecruitsCompat.MaintenanceRefusal.NONE, "Engineer remained busy after cancellation");
        } finally {
            worker.discard();
            tower.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void groupMountRecall(GameTestHelper helper) {
        Vec3 origin = Vec3.atCenterOf(helper.absolutePos(new BlockPos(8, 2, 8)));
        ServerPlayer commander = SiegeGameTestPlayers.create(helper.getLevel());
        commander.setPos(origin);
        UUID group = UUID.randomUUID();
        TowerCrossbowEntity crossbow = SiegeworksEntities.TOWER_CROSSBOW_ENTITY.get().create(helper.getLevel());
        crossbow.setPos(origin);
        crossbow.claimOwnership(commander.getUUID());
        helper.getLevel().addFreshEntity(crossbow);
        SiegeEngineerEntity selected = engineer(helper, commander, origin);
        SiegeEngineerEntity otherGroup = engineer(helper, commander, origin.add(2, 0, 0));
        SiegeEngineerEntity foreign = engineer(helper, commander, origin.add(4, 0, 0));
        SiegeEngineerEntity distant = engineer(helper, commander, origin.add(205, 0, 0));
        var units = List.of(selected, otherGroup, foreign, distant);
        for (var unit : units) {
            unit.setGroupUUID(group);
            unit.setMountUUID(Optional.of(crossbow.getUUID()));
            unit.setShouldMount(false);
            unit.dismount = 180;
        }
        otherGroup.setGroupUUID(UUID.randomUUID());
        foreign.setOwnerUUID(Optional.of(UUID.randomUUID()));
        helper.assertTrue(selected.startRiding(crossbow, true), "Engineer could not man the crossbow");
        var buffer = new net.minecraft.network.FriendlyByteBuf(io.netty.buffer.Unpooled.buffer());
        RecruitsSiegeCommandC2SPayload packet;
        try {
            RecruitsSiegeCommandC2SPayload.encode(new RecruitsSiegeCommandC2SPayload(
                    RecruitsSiegeCommandC2SPayload.ACTION_RETURN_TO_MOUNT, List.of(group)), buffer);
            packet = RecruitsSiegeCommandC2SPayload.decode(buffer);
        } finally {
            buffer.release();
        }
        RecruitsCompat.handleSiegeCommand(commander, packet.action(), packet.groupIds(),
                packet.targetPos(), packet.targetEntityId(), packet.siegeTypeId());
        helper.assertTrue(selected.getVehicle() == crossbow, "Return dismounted the seated engineer");
        selected.stopRiding();
        selected.setShouldMount(false);
        selected.dismount = 180;
        RecruitsCompat.handleSiegeCommand(commander, packet.action(), packet.groupIds(),
                packet.targetPos(), packet.targetEntityId(), packet.siegeTypeId());
        helper.assertTrue(selected.getShouldMount() && selected.dismount == 0
                && crossbow.getUUID().equals(selected.getMountUUID()), "Return lost the saved mount or did not issue boarding");
        helper.assertTrue(!otherGroup.getShouldMount() && !foreign.getShouldMount() && !distant.getShouldMount(),
                "Return affected another group, another owner or an out-of-range recruit");
        units.forEach(net.minecraft.world.entity.Entity::discard);
        crossbow.discard();
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void marchQueue(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = Vec3.atCenterOf(helper.absolutePos(new BlockPos(8, 8, 8)));
        var commander = SiegeGameTestPlayers.create(level);
        commander.setPos(origin);
        var tower = SiegeworksEntities.SIEGE_TOWER_ENTITY.get().create(level);
        tower.setPos(origin);
        tower.claimOwnership(commander.getUUID());
        level.addFreshEntity(tower);
        var driver = engineer(helper, commander, origin.add(2, 0, 0));
        driver.setGroupUUID(UUID.randomUUID());
        var start = BlockPos.containing(origin);
        helper.assertTrue(RecruitsCompat.driveMachine(commander, tower, null, true), "Missing driver");
        helper.assertTrue(!driver.getShouldMount(), "Preview assigned a driver");
        for (int i = 0; i < 16; i++) {
            helper.assertTrue(RecruitsCompat.queueDrive(commander, tower, start.east(i), false), "Leg " + i);
        }
        for (boolean preview : new boolean[]{true, false}) {
            helper.assertTrue(!RecruitsCompat.queueDrive(commander, tower, start.west(), preview), "Queue overflow");
        }
        helper.assertTrue(RecruitsCompat.routeOf(tower, commander.getUUID()).size() == 16, "Lost route");
        helper.assertTrue(RecruitsCompat.driveMachine(commander, tower, start.west(), false), "Replace refused");
        helper.assertTrue(RecruitsCompat.routeOf(tower, commander.getUUID()).equals(List.of(start.west())), "Old legs left");
        RecruitsCompat.haltMachine(commander, tower, false);
        RecruitsCompat.leaveEngine(commander, driver);
        driver.discard();
        tower.discard();
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void boardingRedirect(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = Vec3.atCenterOf(helper.absolutePos(new BlockPos(8, 8, 8)));
        var commander = SiegeGameTestPlayers.create(level);
        commander.setPos(origin);
        var first = SiegeworksEntities.SIEGE_TOWER_ENTITY.get().create(level);
        var second = SiegeworksEntities.SIEGE_TOWER_ENTITY.get().create(level);
        first.setPos(origin);
        second.setPos(origin.add(6, 0, 0));
        for (var tower : List.of(first, second)) {
            tower.claimOwnership(commander.getUUID());
            level.addFreshEntity(tower);
        }
        var driver = engineer(helper, commander, origin.add(3, 0, 1));
        var pusher = engineer(helper, commander, origin.add(3, 0, 4));
        var crew = List.of(driver, pusher);
        var destination = BlockPos.containing(origin.add(0, 0, 12));
        pusher.setFollowState(0);
        pusher.setMovePos(destination);
        pusher.setShouldMovePos(true);
        for (var tower : List.of(first, first, second)) {
            helper.assertTrue(RecruitsCompat.crewTower(commander, tower, crew::contains) == 2, "Crew refused");
            helper.assertTrue(tower.isPusher(pusher) && !pusher.getShouldMovePos(), "Pusher not assigned");
        }
        helper.assertTrue(!first.isPusher(pusher), "Old tower kept the pusher");
        helper.assertTrue(first.getOperator() == null && second.getOperator() == null, "Driver still on foot");
        crew.forEach(unit -> RecruitsCompat.leaveEngine(commander, unit));
        helper.assertTrue(!second.isPusher(pusher), "Cancelled seat still reserved");
        helper.assertTrue(pusher.getShouldMovePos() && destination.equals(pusher.getMovePos()), "Lost move order");
        crew.forEach(unit -> unit.discard());
        first.discard();
        second.discard();
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void crewSeatPriority(GameTestHelper helper) {
        assertTowerCrew(helper, false);
    }

    @GameTest(template = "empty")
    public static void boardingSeatPriority(GameTestHelper helper) {
        assertTowerCrew(helper, true);
    }

    private static void assertTowerCrew(GameTestHelper helper, boolean boardCommand) {
        Vec3 origin = Vec3.atCenterOf(helper.absolutePos(new BlockPos(8, 8, 8)));
        ServerPlayer commander = SiegeGameTestPlayers.create(helper.getLevel());
        commander.setPos(origin);
        SiegeTowerEntity tower = SiegeworksEntities.SIEGE_TOWER_ENTITY.get().create(helper.getLevel());
        tower.setPos(origin);
        tower.claimOwnership(commander.getUUID());
        helper.getLevel().addFreshEntity(tower);
        List<SiegeEngineerEntity> crew = new ArrayList<>();
        for (int index = 0; index < 8; index++) {
            crew.add(engineer(helper, commander, origin.add(0, 0, index + 1)));
        }
        int assigned = boardCommand
                ? RecruitsCompat.applyTowerCrew(commander, tower, RecruitsTowerCrewC2SPayload.ACTION_BOARD, crew::contains)
                : RecruitsCompat.crewTower(commander, tower, crew::contains);
        helper.assertTrue(assigned == 8, "Crew command accepted only " + assigned + " engineers");
        for (SiegeEngineerEntity unit : crew) {
            helper.assertTrue(unit.startRiding(tower, true), "Reserved crew member could not board");
        }
        helper.assertTrue(crew.stream().filter(tower::isOperator).count() == 1, "Tower did not get one driver");
        helper.assertTrue(crew.stream().filter(tower::isPusher).count() == 5,
                "Extra engineers went inside before the five push bars were filled");
        helper.assertTrue(crew.stream().filter(tower::isInteriorPassenger).count() == 2,
                "Remaining engineers did not get interior seats");
        crew.forEach(unit -> { unit.stopRiding(); unit.discard(); });
        tower.discard();
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void fireOrderPreview(GameTestHelper helper) {
        var origin = Vec3.atCenterOf(helper.absolutePos(new BlockPos(8, 10, 8)));
        var commander = SiegeGameTestPlayers.create(helper.getLevel());
        commander.setPos(origin);
        var engineer = engineer(helper, commander, origin);
        engineer.setGroupUUID(UUID.randomUUID());
        var engine = SiegeworksEntities.TOWER_CROSSBOW_ENTITY.get().create(helper.getLevel());
        engine.setPos(origin);
        engine.claimOwnership(commander.getUUID());
        helper.getLevel().addFreshEntity(engine);
        helper.assertTrue(engineer.startRiding(engine, true), "Cannot seat engineer");
        engine.setOperator(engineer);
        engineer.setShouldStrategicFire(false);
        var target = BlockPos.containing(origin);
        for (boolean preview : new boolean[]{true, false}) {
            helper.assertTrue(!RecruitsCompat.applyFireOrder(commander, engine, -1, target, preview),
                    "Accepted an unknown packet action");
            helper.assertTrue(!RecruitsCompat.applyFireOrder(commander, engine,
                    RecruitsCompat.FireOrder.POSITION, null, preview), "Accepted a missing target");
        }
        helper.assertTrue(RecruitsCompat.applyFireOrder(commander, engine,
                RecruitsSiegeCommandC2SPayload.ACTION_FIRE_POSITION, target, true), "Valid preview rejected");
        helper.assertTrue(!engineer.getShouldStrategicFire(), "Preview issued an order");
        helper.assertTrue(RecruitsCompat.applyFireOrder(commander, engine,
                RecruitsCompat.FireOrder.POSITION, target, false), "Valid order rejected");
        helper.assertTrue(target.equals(engineer.getStrategicFirePos()), "Wrong target");
        engineer.discard();
        engine.discard();
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void positionOrderFiresWithoutAnRtsZone(GameTestHelper helper) {
        Vec3 origin = Vec3.atCenterOf(helper.absolutePos(new BlockPos(8, 10, 8)));
        ServerPlayer commander = SiegeGameTestPlayers.create(helper.getLevel());
        SiegeEngineerEntity engineer = engineer(helper, commander, origin);
        TowerCrossbowEntity crossbow = SiegeworksEntities.TOWER_CROSSBOW_ENTITY.get().create(helper.getLevel());
        crossbow.setPos(origin);
        crossbow.claimOwnership(commander.getUUID());
        helper.getLevel().addFreshEntity(crossbow);
        helper.assertTrue(engineer.startRiding(crossbow, true), "Engineer could not man crossbow");
        crossbow.setOperator(engineer);
        crossbow.setAmmoLoaded("siegeworks:tower_crossbow_bolt");
        crossbow.setWindingTime(0);
        crossbow.setCooldown(0);
        engineer.setStrategicFirePos(BlockPos.containing(origin.add(0, 1, 20)));
        engineer.setShouldStrategicFire(true);
        engineer.setShouldRanged(true);
        var controller = new SiegeworksRecruitController(engineer, crossbow);
        boolean foundTarget = controller.updateAttacking();
        helper.assertTrue(foundTarget, "Point order was rejected because it had no RTS fire zone");
        for (int tick = 0; tick < 120 && crossbow.hasAmmoLoaded(); tick++) {
            crossbow.onSiegeTick(helper.getLevel());
            controller.updateAttacking();
        }
        helper.assertTrue(!crossbow.hasAmmoLoaded(), "Engineer aimed but did not fire at the point");
        var shots = new ArrayList<net.minecraft.world.entity.Entity>();
        for (var entity : helper.getLevel().getAllEntities()) {
            if (entity instanceof net.minecraft.world.entity.projectile.Projectile projectile
                    && (projectile.getOwner() == crossbow || projectile.getOwner() == engineer)) shots.add(entity);
        }
        shots.forEach(net.minecraft.world.entity.Entity::discard);
        engineer.stopRiding();
        engineer.discard();
        crossbow.discard();
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void pointOrderReplacesZone(GameTestHelper helper) {
        Vec3 origin = Vec3.atCenterOf(helper.absolutePos(new BlockPos(2, 2, 2)));
        ServerPlayer commander = SiegeGameTestPlayers.create(helper.getLevel());
        commander.setPos(origin);
        commander.setYRot(0);
        commander.setXRot(0);
        BlockPos wall = BlockPos.containing(origin.add(0, commander.getEyeHeight(), 3));
        helper.getLevel().setBlock(wall, Blocks.STONE.defaultBlockState(), 3);
        HitResult hit = commander.pick(200, 1, true);
        helper.assertTrue(hit instanceof BlockHitResult && hit.getType() == HitResult.Type.BLOCK,
                "Test player did not point at a block: eye=" + commander.getEyePosition()
                        + ", view=" + commander.getViewVector(1) + ", wall=" + wall + ", hit=" + hit.getLocation() + "/" + hit.getType());
        BlockPos target = ((BlockHitResult) hit).getBlockPos();
        SiegeEngineerEntity engineer = engineer(helper, commander, origin.add(1, 0, 0));
        engineer.setStrategicFirePos(target);
        me.mss1r.siegeworks.platform.SiegePlatform.persistentData(engineer).put("SiegeworksFireZone", new CompoundTag());
        CommandEvents.onStrategicFireCommand(commander, commander.getUUID(), engineer, null, true);
        helper.assertTrue(engineer.getShouldStrategicFire(), "Native command did not accept the engineer");
        helper.assertTrue(!me.mss1r.siegeworks.platform.SiegePlatform.persistentData(engineer).contains("SiegeworksFireZone"),
                "Old zone survived a new point order at its center");
        helper.assertTrue(target.equals(engineer.getStrategicFirePos()), "Native target was changed");
        engineer.discard();
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void savedPointKeepsZone(GameTestHelper helper) {
        SiegeEngineerEntity engineer = engineer(helper, SiegeGameTestPlayers.create(helper.getLevel()),
                Vec3.atCenterOf(helper.absolutePos(new BlockPos(8, 8, 8))));
        engineer.setStrategicFirePos(helper.absolutePos(new BlockPos(8, 8, 16)));
        me.mss1r.siegeworks.platform.SiegePlatform.persistentData(engineer).put("SiegeworksFireZone", new CompoundTag());
        CompoundTag saved = new CompoundTag();
        engineer.addAdditionalSaveData(saved);
        engineer.readAdditionalSaveData(saved);
        helper.assertTrue(me.mss1r.siegeworks.platform.SiegePlatform.persistentData(engineer).contains("SiegeworksFireZone"),
                "Loading an engineer's saved position deleted its fire zone");
        engineer.discard();
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void machinePathfinding(GameTestHelper helper) {
        var level = helper.getLevel();
        Vec3 origin = Vec3.atCenterOf(helper.absolutePos(new BlockPos(8, 8, 8)));
        var tower = SiegeworksEntities.SIEGE_TOWER_ENTITY.get().create(level);
        tower.setPos(origin);
        level.addFreshEntity(tower);
        var recruit = engineer(helper, SiegeGameTestPlayers.create(level), origin.add(10, 0, 0));
        var evaluator = new com.talhanation.recruits.entities.ai.navigation.RecruitsPathNodeEvaluator();
        BlockPos center = BlockPos.containing(origin);
        var region = new net.minecraft.world.level.PathNavigationRegion(level, center.offset(-32, -32, -32), center.offset(32, 32, 32));
        evaluator.prepare(region, recruit);
        int checked = 0;
        try {
            for (BlockPos node : BlockPos.betweenClosed(center.offset(-4, 0, -4), center.offset(4, 8, 4))) {
                if (!me.mss1r.axiomata.collision.system.StructurePathfindingSystem.blocked(recruit, node.getX(), node.getY(), node.getZ())) continue;
                //? if <1.21 {
                /*var type = evaluator.getBlockPathType(level, node.getX(), node.getY(), node.getZ(), recruit);
                helper.assertTrue(type == net.minecraft.world.level.pathfinder.BlockPathTypes.BLOCKED,
                        "Recruits bypassed structure collision classification at " + node + ": " + type);
                *///?} else {
                var context = new net.minecraft.world.level.pathfinder.PathfindingContext(region, recruit);
                var type = evaluator.getPathTypeOfMob(context, node.getX(), node.getY(), node.getZ(), recruit);
                helper.assertTrue(type == net.minecraft.world.level.pathfinder.PathType.BLOCKED,
                        "Recruits bypassed inherited structure collision classification at " + node + ": " + type);
                //?}
                checked++;
            }
            helper.assertTrue(checked > 0, "The navigation fixture did not sample any physical machine cells");
        } finally {
            evaluator.done();
            recruit.discard();
            tower.discard();
        }
        helper.succeed();
    }

    private static SiegeEngineerEntity engineer(GameTestHelper helper, ServerPlayer commander, Vec3 position) {
        SiegeEngineerEntity engineer = RecruitsTestSuites.<SiegeEngineerEntity>entityType("siege_engineer").create(helper.getLevel());
        engineer.setPos(position);
        engineer.setNoAi(true);
        engineer.setOwnerUUID(Optional.of(commander.getUUID()));
        engineer.setIsOwned(true);
        engineer.setListen(true);
        helper.getLevel().addFreshEntity(engineer);
        return engineer;
    }
}
