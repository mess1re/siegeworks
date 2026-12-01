package me.mss1r.siegeworks.gametest;

import java.util.List;
import me.mss1r.siegeworks.registry.SiegeworksEntities;
import me.mss1r.siegeworks.gameplay.crew.SiegePassengerPhysics;
import me.mss1r.siegeworks.entity.base.AbstractSiegeEntity;
import me.mss1r.siegeworks.entity.siege.CargoWagonEntity;
import me.mss1r.siegeworks.entity.siege.AbstractFieldGunEntity;
import me.mss1r.siegeworks.entity.siege.CulverinEntity;
import me.mss1r.siegeworks.entity.siege.NavalCannonElevation;
import me.mss1r.siegeworks.entity.siege.NavalCannonEntity;
import me.mss1r.siegeworks.entity.siege.SerpentineEntity;
import me.mss1r.axiomata.collision.CollisionGroup;
import me.mss1r.axiomata.collision.CollisionPart;
import me.mss1r.axiomata.collision.StructureCollisionResolver;
import me.mss1r.siegeworks.gameplay.collision.generated.GeneratedCollisionShapes;
import me.mss1r.siegeworks.gameplay.towing.NavalCannonRampPath;
import me.mss1r.siegeworks.gameplay.towing.WagonLoadingGear;
import me.mss1r.siegeworks.platform.MinecraftVersionCompat;
import me.mss1r.siegeworks.registry.SiegeworksItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class FieldGunCollisionGameTests {
    public static final String NAMESPACE = StructureCollisionGameTests.NAMESPACE;
    private static final double EPSILON = 1.0E-7D;

    private FieldGunCollisionGameTests() {
    }

    @GameTest(template = "empty")
    public static void groundDeploymentUsesCollisionSurfaceAndRequiresClearance(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos fence = helper.absolutePos(new BlockPos(6, 2, 6));
        level.setBlockAndUpdate(fence, Blocks.OAK_FENCE.defaultBlockState());
        Vec3 location = Vec3.atBottomCenterOf(fence).add(0, 1.5D, 0);
        var operator = SiegeGameTestPlayers.createRideable(level);
        operator.setPos(location.add(0, 0, -2));
        var item = SiegeworksItems.NAVAL_CANNON_SPAWNER.get();
        operator.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
        var context = new UseOnContext(operator, InteractionHand.MAIN_HAND,
                new BlockHitResult(location, Direction.UP, fence, false));
        BlockPos obstruction = fence.above(2);
        level.setBlockAndUpdate(obstruction, Blocks.STONE.defaultBlockState());
        helper.assertTrue(item.useOn(context) == net.minecraft.world.InteractionResult.FAIL
                        && operator.getMainHandItem().getCount() == 1,
                "Blocked ground placement consumed a spawner or accepted the carriage");
        level.removeBlock(obstruction, false);
        helper.assertTrue(item.useOn(context).consumesAction(), "Clear ground placement failed");
        var guns = level.getEntitiesOfClass(NavalCannonEntity.class, new AABB(fence).inflate(3));
        helper.assertTrue(guns.size() == 1 && Math.abs(guns.get(0).getY() - location.y) < EPSILON,
                "The carriage was not placed on the collision surface of the fence");
        guns.get(0).discard();
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void deployingNavalCannonKeepsNeutralElevationOnFirstTick(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos floor = helper.absolutePos(new BlockPos(6, 1, 6));
        level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        var player = SiegeGameTestPlayers.createRideable(level);
        player.setPos(Vec3.atBottomCenterOf(floor.above()).add(0.0D, 0.0D, -2.0D));
        var item = SiegeworksItems.NAVAL_CANNON_SPAWNER.get();
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
        BlockHitResult hit = new BlockHitResult(Vec3.atBottomCenterOf(floor.above()), Direction.UP, floor, false);
        helper.assertTrue(item.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit)).consumesAction(),
                "Naval cannon deployment failed");
        var guns = level.getEntitiesOfClass(NavalCannonEntity.class, new AABB(floor).inflate(2.0D));
        helper.assertTrue(guns.size() == 1, "Deployment did not spawn the naval cannon");
        NavalCannonEntity gun = guns.get(0);
        helper.assertTrue(Math.abs(gun.getTrackedPitch() + NavalCannonElevation.NEUTRAL) < 0.001F,
                "Deployment reset the cannon's authored elevation");
        gun.tick();
        helper.assertTrue(Math.abs(gun.getTrackedPitch() + NavalCannonElevation.NEUTRAL) < 0.001F,
                "The cannon shifted from neutral on its first tick");
        gun.discard();
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void wagonLoadsAndUnloadsTheSameCannon(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(6, 2, 11));
        for (int lateral = -3; lateral <= 3; lateral++) {
            for (int depth = -9; depth <= 5; depth++) {
                level.setBlockAndUpdate(origin.offset(lateral, -1, depth), Blocks.STONE.defaultBlockState());
            }
        }
        var wagon = SiegeworksEntities.CARGO_WAGON_ENTITY.get().create(level);
        var gun = SiegeworksEntities.NAVAL_CANNON_ENTITY.get().create(level);
        wagon.setPos(Vec3.atBottomCenterOf(origin));
        wagon.applyYaw(0.0F);
        wagon.setOnGround(true);
        level.addFreshEntity(wagon);
        var entrance = NavalCannonRampPath.at(0.0D);
        Vec3 landing = wagon.collisionTransform().toWorld(new Vec3(0.0D, 0.0D, -entrance.depth()));
        gun.setPos(landing);
        gun.applyYaw(0.0F);
        gun.setHealth(40.0F);
        gun.setLoadStage(2);
        level.addFreshEntity(gun);
        var operator = SiegeGameTestPlayers.createRideable(level);
        operator.setPos(wagon.collisionTransform().toWorld(new Vec3(0.0D, 0.0D, -2.25D)));
        operator.setShiftKeyDown(true);
        wagon.interact(operator, InteractionHand.MAIN_HAND);
        helper.assertTrue(!wagon.rampsDeployed() && wagon.towingProfile() == null,
                "The wagon accepted cargo or towing during deployment");
        for (int tick = 0; tick < WagonLoadingGear.DURATION; tick++) wagon.onSiegeTick(level);
        helper.assertTrue(wagon.rampsDeployed(), "The clear loading area did not deploy the ramps");
        for (var ramp : wagon.collisionGroups()) {
            if (!ramp.name().startsWith("ramp_")) continue;
            AABB plank = ramp.shape().enclosingBounds();
            Vec3 toe = ramp.pose().toStructure(new Vec3(plank.getCenter().x, plank.minY, plank.minZ));
            helper.assertTrue(Math.abs(toe.y) < 0.0001D, "Ramp collision does not meet the ground");
        }
        operator.setShiftKeyDown(false);
        operator.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.LEAD));
        gun.interact(operator, InteractionHand.MAIN_HAND);
        wagon.interact(operator, InteractionHand.MAIN_HAND);
        helper.assertTrue(gun.getVehicle() == wagon && wagon.cargo() == gun, "Lead did not connect the original cannon");
        helper.assertTrue(!gun.canOperate(operator), "Cannon could still be operated while on the wagon");

        operator.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        wagon.interact(operator, InteractionHand.MAIN_HAND);
        for (int tick = 0; tick < 25; tick++) wagon.onSiegeTick(level);
        double beforePause = wagon.cargoPose(1.0F).depth();
        helper.assertTrue(beforePause < entrance.depth(), "Winch did not move the cannon");
        wagon.interact(operator, InteractionHand.MAIN_HAND);
        wagon.onSiegeTick(level);
        helper.assertTrue(wagon.cargoPose(1.0F).depth() == beforePause, "Winch did not pause");
        wagon.interact(operator, InteractionHand.MAIN_HAND);
        for (int tick = 0; tick < 185; tick++) wagon.onSiegeTick(level);
        helper.assertTrue(!wagon.rampsDeployed() && wagon.cargo() == gun, "Winch did not secure the cannon");
        helper.assertTrue(wagon.towingProfile() == null, "The wagon allowed hitching before the ramps were stowed");
        for (int tick = 0; tick < WagonLoadingGear.DURATION; tick++) wagon.onSiegeTick(level);
        Horse horse = EntityType.HORSE.create(level);
        helper.assertTrue(horse != null && wagon.canAddPassenger(horse), "Secured load blocks hitching a horse");
        horse.setTamed(true);
        horse.getSlot(400).set(new ItemStack(Items.SADDLE));
        helper.assertTrue(horse.isSaddled(), "The test horse must be saddled");
        horse.setPos(wagon.collisionTransform().toWorld(new Vec3(0.0D, 0.0D, 3.0D)));
        level.addFreshEntity(horse);
        operator.setPos(wagon.collisionTransform().toWorld(new Vec3(1.0D, 0.0D, 2.5D)));
        operator.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.LEAD, 2));
        operator.interactOn(horse, InteractionHand.MAIN_HAND);
        helper.assertTrue(horse.getLeashHolder() == operator, "Using a lead did not leash the test horse");
        float wagonHeading = wagon.collisionTransform().yawDegrees();
        operator.interactOn(wagon, InteractionHand.MAIN_HAND);
        helper.assertTrue(horse.getVehicle() == wagon && !horse.isLeashed(),
                "Using the lead on the loaded wagon did not hitch the horse");
        wagon.positionRider(horse);
        Vec3 straightSeat = wagon.collisionTransform().toLocal(horse.position());
        helper.assertTrue(straightSeat.z > 3.9D && Math.abs(straightSeat.x) < 0.01D
                        && Math.abs(Mth.wrapDegrees(wagon.collisionTransform().yawDegrees() - wagonHeading)) < 0.01F,
                "Hitching placed the horse away from the shafts or rotated the wagon");
        assertShaftsInsideHorseCollar(helper, wagon, horse);
        helper.assertTrue(operator.startRiding(horse, true), "Driver could not take the reins");
        wagon.setMovementInput(0.0F, 1.0F);
        for (int tick = 0; tick < 80; tick++) {
            me.mss1r.siegeworks.gameplay.movement.SiegeMovementPhysics.updateSiegeVelocity(wagon);
            wagon.positionRider(horse);
        }
        helper.assertTrue(Math.abs(Mth.wrapDegrees(wagon.getYRot() - wagonHeading)) < 0.01F,
                "The stationary chassis turned when only the animal should step sideways");
        operator.stopRiding();
        wagon.positionRider(horse);
        Vec3 turnedSeat = wagon.collisionTransform().toLocal(horse.position());
        helper.assertTrue(Math.abs(turnedSeat.x) > 1.0D
                        && Math.abs(Mth.wrapDegrees(wagon.getPassengerVisualYaw(horse) - wagonHeading)) > 30.0F,
                "The horse did not turn with the front axle");
        assertShaftsInsideHorseCollar(helper, wagon, horse);
        Vec3 footing = horse.position();
        horse.setPos(footing.add(0, 0.5D, 0));
        assertShaftsInsideHorseCollar(helper, wagon, horse);
        horse.setPos(footing);
        operator.interactOn(wagon, InteractionHand.MAIN_HAND);
        helper.assertTrue(horse.getVehicle() != wagon && horse.getLeashHolder() == operator,
                "Using the lead a second time did not unhitch the horse");
        horse.discard();
        wagon.setMovementInput(0.0F, 0.0F);

        operator.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        operator.setPos(wagon.collisionTransform().toWorld(new Vec3(0.0D, 0.0D, -2.25D)));
        operator.setShiftKeyDown(true);
        wagon.interact(operator, InteractionHand.MAIN_HAND);
        for (int tick = 0; tick < WagonLoadingGear.DURATION; tick++) wagon.onSiegeTick(level);
        operator.setShiftKeyDown(false);
        wagon.interact(operator, InteractionHand.MAIN_HAND);
        // Lose the landing after the ramps have opened and the winch has started.
        BlockPos floor = BlockPos.containing(landing).below();
        for (BlockPos block : BlockPos.betweenClosed(floor.offset(-1, 0, -1), floor.offset(1, 0, 1))) {
            level.removeBlock(block, false);
        }
        for (int tick = 0; tick < 185; tick++) wagon.onSiegeTick(level);
        helper.assertTrue(wagon.cargo() == gun, "Winch released the cannon over a hole");
        for (BlockPos block : BlockPos.betweenClosed(floor.offset(-1, 0, -1), floor.offset(1, 0, 1))) {
            level.setBlockAndUpdate(block, Blocks.STONE.defaultBlockState());
        }
        BlockPos obstruction = BlockPos.containing(landing.add(0, 0.95D, 1.75D));
        level.setBlockAndUpdate(obstruction, Blocks.STONE.defaultBlockState());
        wagon.interact(operator, InteractionHand.MAIN_HAND);
        for (int tick = 0; tick < 185; tick++) wagon.onSiegeTick(level);
        helper.assertTrue(wagon.cargo() == gun, "Winch released the cannon with its barrel inside a block");
        level.removeBlock(obstruction, false);
        wagon.interact(operator, InteractionHand.MAIN_HAND);
        for (int tick = 0; tick < 185; tick++) wagon.onSiegeTick(level);
        helper.assertTrue(wagon.cargo() == null && !gun.isPassenger(), "Cannon was not released at the foot of the ramps");
        helper.assertTrue(gun.getHealth() == 40.0F && gun.getLoadStage() == 2, "Transport modified the cannon's state");
        helper.assertTrue(gun.position().distanceToSqr(landing) < 1.0E-10D, "Cannon was released inside the floor");
        helper.onEachTick(() -> {
            helper.assertTrue(Math.abs(gun.getY() - landing.y) < EPSILON && gun.onGround(),
                    "Unloaded cannon lost ground contact at " + gun.position());
        });
        helper.runAfterDelay(25, () -> {
            gun.discard();
            wagon.discard();
            helper.succeed();
        });
    }

    private static void assertShaftsInsideHorseCollar(GameTestHelper helper, CargoWagonEntity wagon, Horse horse) {
        int sides = 0;
        for (var group : wagon.collisionGroups()) {
            if (!group.name().startsWith("shaft_")) continue;
            AABB stock = group.parts().get(0).box();
            Vec3 tip = wagon.collisionTransform().toWorld(group.fromGroup(new Vec3(0, 0, stock.maxZ)));
            Vec3 root = wagon.collisionTransform().toWorld(group.fromGroup(Vec3.ZERO));
            // Measure in the rendered adult horse model's pixels.
            float yaw = horse.yBodyRot * Mth.DEG_TO_RAD;
            Vec3 origin = horse.position().add(0, 0.0011D, 0);
            Vec3 start = root.subtract(origin).yRot(yaw).scale(16 / 1.1D);
            Vec3 end = tip.subtract(origin).yRot(yaw).scale(16 / 1.1D);
            helper.assertTrue(start.z < 6 - 0.68D && end.z > 6 + 0.68D,
                    "Shaft must pass through both faces of the collar: " + start + " to " + end);
            Vec3 crossing = start.lerp(end, (6 - start.z) / (end.z - start.z));
            double underside = crossing.y - 1.0D / 1.1D;
            helper.assertTrue(Math.abs(Math.abs(crossing.x) - 7) < 0.01D && Math.abs(underside - 15.66D) <= 0.08D,
                    "Shaft must sit on the lower strap of the rendered collar: " + crossing);
            helper.assertTrue(Math.abs(crossing.distanceTo(end) * 1.1D - 3) < 0.01D,
                    "The wagon shaft must extend three world-model pixels past the center of the ring");
            sides |= crossing.x < 0 ? 1 : 2;
        }
        helper.assertTrue(sides == 3, "Both sides of the collar must receive a shaft");
    }

    @GameTest(template = "empty")
    public static void wagonKeepsItemSlotsAndDoesNotOpenRampsWhileLoaded(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(6, 2, 11));
        for (int lateral = -2; lateral <= 2; lateral++) {
            for (int depth = -9; depth <= 2; depth++) {
                level.setBlockAndUpdate(origin.offset(lateral, -1, depth), Blocks.STONE.defaultBlockState());
            }
        }
        var wagon = SiegeworksEntities.CARGO_WAGON_ENTITY.get().create(level);
        wagon.setOnGround(true);
        wagon.setPos(Vec3.atBottomCenterOf(origin));
        var operator = SiegeGameTestPlayers.createRideable(level);
        operator.setPos(wagon.collisionTransform().toWorld(new Vec3(0.0D, 0.0D, -2.25D)));
        operator.setShiftKeyDown(true);
        wagon.interact(operator, InteractionHand.MAIN_HAND);
        for (int tick = 0; tick < WagonLoadingGear.DURATION; tick++) wagon.onSiegeTick(level);
        helper.assertTrue(wagon.rampsDeployed(), "The item-mode test did not start on a clear loading area");
        wagon.interact(operator, InteractionHand.MAIN_HAND);
        for (int tick = 0; tick < WagonLoadingGear.DURATION; tick++) wagon.onSiegeTick(level);
        var stored = new CompoundTag();
        wagon.addAdditionalSaveData(stored);
        var stack = MinecraftVersionCompat.writeItem(new ItemStack(Items.IRON_INGOT, 13), level.registryAccess());
        stack.putByte("Slot", (byte) 26);
        var inventory = new ListTag();
        inventory.add(stack);
        stored.put("CargoItems", inventory);
        wagon.readAdditionalSaveData(stored);

        wagon.interact(operator, InteractionHand.MAIN_HAND);
        helper.assertTrue(!wagon.rampsDeployed(), "The wagon deployed ramps with cargo items aboard");
        var saved = new CompoundTag();
        wagon.addAdditionalSaveData(saved);
        CompoundTag returned = saved.getList("CargoItems", Tag.TAG_COMPOUND).getCompound(0);
        ItemStack returnedStack = MinecraftVersionCompat.readItem(returned, level.registryAccess());
        helper.assertTrue(returned.getByte("Slot") == 26 && returnedStack.is(Items.IRON_INGOT) && returnedStack.getCount() == 13,
                "Saving rearranged the wagon inventory or lost its contents");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void wagonAndNavalCannonWheelRimsHaveNoCollision(GameTestHelper helper) {
        var wagon = SiegeworksEntities.CARGO_WAGON_ENTITY.get().create(helper.getLevel());
        var cannon = SiegeworksEntities.NAVAL_CANNON_ENTITY.get().create(helper.getLevel());
        for (int side : new int[]{-1, 1}) {
            for (int axle : new int[]{-1, 1}) {
                assertWheelRimClear(helper, wagon, side * 21, axle * 20);
            }
            assertWheelRimClear(helper, cannon, side * 7.05, 10.5);
            assertWheelRimClear(helper, cannon, side * 7.05, -12);
        }
        helper.succeed();
    }

    private static void assertWheelRimClear(GameTestHelper helper, AbstractSiegeEntity vehicle,
                                            double xPixels, double zPixels) {
        var frame = vehicle.collisionTransform();
        Vec3 rim = frame.toWorld(new Vec3(xPixels / 16, 0.75 / 16, zPixels / 16));
        helper.assertTrue(!StructureCollisionResolver.intersects(frame, vehicle.collisionGroups(),
                        new AABB(rim, rim).inflate(0.01), 0),
                "Wheel rim has collision on " + vehicle.getType() + " at " + rim);
    }

    @GameTest(template = "empty")
    public static void fieldGunsUseCarriagesAndCannonsWithoutWheels(GameTestHelper helper) {
        SerpentineEntity serpentine = createSerpentine(helper);
        CulverinEntity culverin = createCulverin(helper);

        helper.assertTrue(groupNames(serpentine).equals(List.of("body", "cannon")),
                "Serpentine collision does not separate carriage and cannon");
        helper.assertTrue(groupNames(culverin).equals(List.of("body", "cannon")),
                "Culverin collision does not separate carriage and cannon");
        helper.assertTrue(GeneratedCollisionShapes.SERPENTINE_BODY.parts().size() == 19
                        && GeneratedCollisionShapes.SERPENTINE_CANNON.parts().size() == 7,
                "Serpentine collision does not match its structural model bones");
        helper.assertTrue(GeneratedCollisionShapes.CULVERIN_BODY.parts().size() == 14
                        && GeneratedCollisionShapes.CULVERIN_CANNON.parts().size() == 10,
                "Culverin collision does not match its structural model bones");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void fieldGunAimRaisesCannonAroundAuthoredPivot(GameTestHelper helper) {
        assertAimRaisesCannon(helper, createSerpentine(helper));
        assertAimRaisesCannon(helper, createCulverin(helper));
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void towingTiltsCompleteFieldGunCarriage(GameTestHelper helper) {
        SerpentineEntity serpentine = createSerpentine(helper);
        CollisionGroup parkedBody = serpentine.collisionGroups().get(0);
        Vec3 trail = new Vec3(0.0D, 0.45D, -2.5D);
        Vec3 parkedTrail = parkedBody.fromGroup(trail);

        Horse horse = EntityType.HORSE.create(helper.getLevel());
        helper.assertTrue(horse != null && horse.startRiding(serpentine, true),
                "Serpentine rejected its draft mount");
        CollisionGroup towedBody = serpentine.collisionGroups().get(0);
        CollisionGroup towedCannon = serpentine.collisionGroups().get(1);
        Vec3 towedTrail = towedBody.fromGroup(trail);
        Vec3 cannonPivot = GeneratedCollisionShapes.SERPENTINE_CANNON.pivot();

        helper.assertTrue(towedTrail.y > parkedTrail.y + 0.3D,
                "Towing did not lift the Serpentine trail");
        helper.assertTrue(towedBody.fromGroup(cannonPivot).distanceToSqr(
                        towedCannon.fromGroup(cannonPivot)) < EPSILON,
                "Towed carriage and cannon disagree at their shared aim pivot");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void towedFieldGunStopsWhereItsHorseMeetsAWall(GameTestHelper helper) {
        CulverinEntity gun = hitchedCulverin(helper, 0.0F);
        Horse horse = (Horse) gun.getTowingMounts().get(0);
        int wallZ = helper.absolutePos(BlockPos.ZERO).getZ() + 16;
        wall(helper, 16, 16);
        double startZ = gun.getZ();
        double[] lastZ = {startZ};
        int[] stillTicks = {0};
        helper.onEachTick(() -> {
            gun.setMovementInput(1.0F, 0.0F);
            stillTicks[0] = Math.abs(gun.getZ() - lastZ[0]) < 1.0E-4D ? stillTicks[0] + 1 : 0;
            lastZ[0] = gun.getZ();
            assertHorseClear(helper, horse);
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(horse.getZ() > gun.getZ(), "The horse does not lead the towed Culverin");
            helper.assertTrue(gun.getZ() > startZ + 3.0D, "The towed Culverin did not drive toward the wall");
            helper.assertTrue(stillTicks[0] > 20, "The towed Culverin is still driving");
            helper.assertTrue(horse.getBoundingBox().maxZ > wallZ - 0.5D,
                    "The towed Culverin stopped short of the wall: gun=" + gun.position()
                            + ", horse=" + horse.getBoundingBox() + ", wallZ=" + wallZ);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void towedFieldGunCannotDriveItsHorseThroughAWallItTouches(GameTestHelper helper) {
        CulverinEntity gun = hitchedCulverin(helper, 0.0F);
        Horse horse = (Horse) gun.getTowingMounts().get(0);
        double[] front = {Double.NaN};
        helper.runAfterDelay(2, () -> {
            front[0] = horse.getBoundingBox().maxZ;
            int wallStart = Mth.floor(front[0] - 0.3D) - helper.absolutePos(BlockPos.ZERO).getZ();
            wall(helper, wallStart, wallStart + 2);
        });
        helper.onEachTick(() -> {
            if (Double.isNaN(front[0])) {
                return;
            }
            gun.setMovementInput(1.0F, 0.0F);
            helper.assertTrue(horse.getBoundingBox().maxZ <= front[0] + 1.0E-3D,
                    "A towing horse pushed on into a wall it touched");
        });
        helper.runAfterDelay(122, helper::succeed);
    }

    @GameTest(template = "empty", timeoutTicks = 260)
    public static void towedFieldGunTurnsNoHorseIntoAWall(GameTestHelper helper) {
        CulverinEntity gun = hitchedCulverin(helper, -25.0F);
        Horse horse = (Horse) gun.getTowingMounts().get(0);
        wall(helper, 15, 15);
        helper.onEachTick(() -> {
            gun.setMovementInput(1.0F, gun.tickCount / 30 % 2 == 0 ? 1.0F : -1.0F);
            assertHorseClear(helper, horse);
        });
        helper.runAfterDelay(240, helper::succeed);
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void towingHorseStepsUpBeforeItsCulverin(GameTestHelper helper) {
        CulverinEntity gun = hitchedCulverin(helper, 0.0F);
        Horse horse = (Horse) gun.getTowingMounts().get(0);
        BlockPos origin = helper.absolutePos(BlockPos.ZERO);
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(1, 1, 16), origin.offset(38, 1, 31))) {
            helper.getLevel().setBlock(pos, Blocks.STONE.defaultBlockState(), 2);
        }
        double ground = origin.getY() + 1.0D;
        boolean[] ahead = {false};
        helper.onEachTick(() -> {
            gun.setMovementInput(1.0F, 0.0F);
            assertHorseClear(helper, horse);
            if (horse.getY() > ground + 0.99D && gun.getY() < ground + 0.5D) {
                ahead[0] = true;
            }
        });
        helper.succeedWhen(() -> {
            helper.assertTrue(gun.getY() > ground + 0.99D, "The towed Culverin did not climb the step");
            helper.assertTrue(ahead[0], "The horse did not step up before its Culverin");
        });
    }

    @GameTest(template = "empty")
    public static void draftMountDoesNotStepIntoNarrowHeadroom(GameTestHelper helper) {
        var gun = hitchedCulverin(helper, 0);
        var horse = gun.getTowingMounts().get(0);
        BlockPos wall = helper.absolutePos(new BlockPos(20, 1, 16));
        for (int height = 0; height < 3; height++) {
            helper.getLevel().setBlockAndUpdate(wall.above(height), Blocks.STONE.defaultBlockState());
        }
        // The body grazes the wall by 1.5 mm: its upper blocks still obstruct a step.
        Vec3 seat = new Vec3(wall.getX() - horse.getBbWidth() * .5D + .0015D,
                wall.getY(), wall.getZ() + .5D);
        horse.setPos(seat);
        Vec3 feet = SiegePassengerPhysics.mountFooting(gun, horse, seat);
        helper.assertTrue(Math.abs(feet.y - seat.y) < 1E-6,
                "The draft mount stepped into solid headroom at a wall edge: " + seat + " -> " + feet);
        horse.discard();
        gun.discard();
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void drawnFieldCarriageTurnsOnlyAsItRolls(GameTestHelper helper) {
        var gun = hitchedCulverin(helper, 0);
        var horse = gun.getTowingMount();
        gun.positionRider(horse);
        Vec3 feet = horse.position();
        float heading = gun.getYRot();
        gun.setMovementInput(0, 1);
        for (int tick = 0; tick < 12; tick++) {
            me.mss1r.siegeworks.gameplay.movement.SiegeMovementPhysics.updateSiegeVelocity(gun);
            gun.positionRider(horse);
        }
        helper.assertTrue(Math.abs(Mth.wrapDegrees(gun.getYRot() - heading)) < 0.001F
                        && horse.position().subtract(feet).horizontalDistance() < 0.001,
                "Reins alone turned the stationary carriage or moved its horse");
        for (int direction : new int[]{1, -1}) {
            gun.setCurrentDriveSpeed(0);
            gun.setMovementInput(direction, 1);
            float startYaw = gun.getYRot();
            for (int tick = 0; tick < 10; tick++) {
                me.mss1r.siegeworks.gameplay.movement.SiegeMovementPhysics.updateSiegeVelocity(gun);
                gun.positionRider(horse);
            }
            helper.assertTrue(direction * Mth.wrapDegrees(gun.getYRot() - startYaw) < -0.01F,
                    "Rolling the carriage did not steer it in the expected direction");
        }
        horse.discard();
        gun.discard();
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void staleGroundFlagDoesNotLetAnEngineFly(GameTestHelper helper) {
        var gun = createCulverin(helper);
        double before = gun.getY();
        gun.setOnGround(true);
        gun.setDeltaMovement(Vec3.ZERO);
        me.mss1r.siegeworks.gameplay.movement.SiegeMovementPhysics.updateSiegeVelocity(gun);
        helper.assertTrue(gun.getY() < before - .07D, "A stale ground flag suspended the engine in air");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 50)
    public static void hitchedHorseFallsOntoLowerGroundInsteadOfSnapping(GameTestHelper helper) {
        var gun = hitchedCulverin(helper, 0);
        var horse = gun.getTowingMounts().get(0);
        // A horse has just left a raised step while the wheels remain on the lower floor.
        Vec3 seat = gun.position().add(SiegePassengerPhysics.rotatedSeatOffset(gun, horse));
        horse.setPos(seat.x, gun.getY() + 1, seat.z);
        double before = horse.getY();
        gun.positionRider(horse);
        helper.assertTrue(before - horse.getY() > 0 && before - horse.getY() < .1D,
                "The harness snapped its horse down to the ground: " + (before - horse.getY()));
        helper.runAfterDelay(20, () -> {
            helper.assertTrue(Math.abs(horse.getY() - gun.getY()) < .01D, "The horse did not land on the lower floor");
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void repeatedPassengerUpdatesCannotSnapAHorseDownAfterAStep(GameTestHelper helper) {
        var gun = hitchedCulverin(helper, 0);
        var horse = gun.getTowingMounts().get(0);
        Vec3 seat = gun.position().add(SiegePassengerPhysics.rotatedSeatOffset(gun, horse));
        BlockPos step = BlockPos.containing(seat);
        helper.getLevel().setBlockAndUpdate(step, Blocks.STONE.defaultBlockState());
        gun.positionRider(horse);
        double raisedY = horse.getY();
        helper.assertTrue(raisedY > gun.getY() + .9D, "The horse did not step onto the raised block");
        helper.getLevel().setBlockAndUpdate(step, Blocks.AIR.defaultBlockState());
        gun.positionRider(horse);
        helper.assertTrue(horse.getY() >= raisedY - .1D,
                "A second passenger update snapped the horse down in the same tick");
        helper.succeed();
    }

    private static CulverinEntity hitchedCulverin(GameTestHelper helper, float yaw) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(BlockPos.ZERO);
        for (BlockPos pos : BlockPos.betweenClosed(origin, origin.offset(39, 5, 31))) {
            level.setBlock(pos, pos.getY() == origin.getY() ? Blocks.STONE.defaultBlockState()
                    : Blocks.AIR.defaultBlockState(), 2);
        }
        CulverinEntity gun = SiegeworksEntities.CULVERIN_ENTITY.get().create(level);
        helper.assertTrue(gun != null, "Failed to create Culverin");
        gun.moveTo(origin.getX() + 19.5D, origin.getY() + 1.0D, origin.getZ() + 4.5D, yaw, 0.0F);
        level.addFreshEntity(gun);
        Horse horse = EntityType.HORSE.create(level);
        ArmorStand driver = EntityType.ARMOR_STAND.create(level);
        helper.assertTrue(horse != null && driver != null, "Failed to create the team");
        horse.setTamed(true);
        horse.moveTo(gun.getX(), gun.getY(), gun.getZ() + 2.0D, 0.0F, 0.0F);
        driver.moveTo(horse.getX(), horse.getY(), horse.getZ(), 0.0F, 0.0F);
        level.addFreshEntity(horse);
        level.addFreshEntity(driver);
        helper.assertTrue(horse.startRiding(gun, true), "Culverin rejected its draft mount");
        helper.assertTrue(driver.startRiding(horse, true), "The horse took no driver");
        return gun;
    }

    /** A stone wall four blocks high across the floor, between the given relative z rows. */
    private static void wall(GameTestHelper helper, int fromZ, int toZ) {
        BlockPos origin = helper.absolutePos(BlockPos.ZERO);
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(1, 1, fromZ), origin.offset(38, 4, toZ))) {
            helper.getLevel().setBlock(pos, Blocks.STONE.defaultBlockState(), 2);
        }
    }

    private static void assertHorseClear(GameTestHelper helper, Horse horse) {
        if (!horse.isPassenger()) return;
        AABB box = horse.getBoundingBox().deflate(1.0E-3D);
        for (var shape : helper.getLevel().getBlockCollisions(horse, box)) {
            var engine = (AbstractSiegeEntity) horse.getVehicle();
            Vec3 seat = engine.position().add(SiegePassengerPhysics.rotatedSeatOffset(engine, horse));
            helper.fail("A towing horse overlaps blocks: feet=" + horse.position() + " box=" + box
                    + " collision=" + shape.toAabbs() + " engine=" + horse.getVehicle().position()
                    + " yaw=" + horse.getVehicle().getYRot()
                    + " seat=" + seat + " footing=" + SiegePassengerPhysics.mountFooting(engine, horse, seat)
                    + " ticks=" + horse.tickCount + "/" + horse.getVehicle().tickCount);
        }
    }

    @GameTest(template = "empty")
    public static void fieldGunBoundsIncludeFullTrail(GameTestHelper helper) {
        CulverinEntity culverin = createCulverin(helper);
        AABB modelBounds = StructureCollisionResolver.worldBounds(culverin);

        helper.assertTrue(modelBounds != null, "Culverin has no model-derived bounds");
        helper.assertTrue(modelBounds.getZsize() > 3.9D,
                "Culverin model bounds do not reach both its trail and muzzle");
        helper.assertTrue(contains(culverin.getBoundingBoxForCulling(), modelBounds),
                "Culverin culling bounds do not contain its complete model");
        helper.succeed();
    }

    private static boolean contains(AABB outer, AABB inner) {
        return outer.minX <= inner.minX && outer.minY <= inner.minY && outer.minZ <= inner.minZ
                && outer.maxX >= inner.maxX && outer.maxY >= inner.maxY && outer.maxZ >= inner.maxZ;
    }

    private static void assertAimRaisesCannon(GameTestHelper helper, AbstractFieldGunEntity gun) {
        CollisionGroup level = gun.collisionGroups().get(1);
        CollisionPart barrel = level.parts().get(level.parts().size() - 1);
        AABB barrelBox = barrel.box();
        Vec3 muzzle = new Vec3(barrelBox.getCenter().x, barrelBox.getCenter().y, barrelBox.maxZ);
        Vec3 levelMuzzle = level.fromPart(barrel, muzzle);

        gun.setTrackedPitch(gun.getMinAimPitch());
        CollisionGroup raised = gun.collisionGroups().get(1);
        Vec3 raisedMuzzle = raised.fromPart(barrel, muzzle);

        helper.assertTrue(raisedMuzzle.y > levelMuzzle.y + 0.2D,
                gun.getType() + " aim tilted its cannon opposite to the rendered model");
        helper.assertTrue(level.fromGroup(level.shape().pivot()).distanceToSqr(
                        raised.fromGroup(raised.shape().pivot())) < EPSILON,
                gun.getType() + " aim moved its authored cannon pivot");
    }

    private static List<String> groupNames(AbstractFieldGunEntity gun) {
        return gun.collisionGroups().stream().map(CollisionGroup::name).toList();
    }

    private static SerpentineEntity createSerpentine(GameTestHelper helper) {
        SerpentineEntity gun = SiegeworksEntities.SERPENTINE_ENTITY.get().create(helper.getLevel());
        helper.assertTrue(gun != null, "Failed to create Serpentine");
        placeAtTestCenter(helper, gun);
        return gun;
    }

    private static CulverinEntity createCulverin(GameTestHelper helper) {
        CulverinEntity gun = SiegeworksEntities.CULVERIN_ENTITY.get().create(helper.getLevel());
        helper.assertTrue(gun != null, "Failed to create Culverin");
        placeAtTestCenter(helper, gun);
        return gun;
    }

    private static void placeAtTestCenter(GameTestHelper helper, AbstractFieldGunEntity gun) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(BlockPos.ZERO);
        gun.setPos(origin.getX() + 8.0D, origin.getY() + 4.0D, origin.getZ() + 8.0D);
        level.addFreshEntity(gun);
    }
}
