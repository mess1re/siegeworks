package me.mss1r.siegeworks.gametest;

import me.mss1r.axiomata.collision.CollisionGroup;
import me.mss1r.axiomata.collision.StructureCollisionResolver;
import me.mss1r.axiomata.collision.StructureTransform;
import me.mss1r.siegeworks.entity.base.AbstractSiegeEntity;
import me.mss1r.siegeworks.gameplay.collision.SiegeTerrainCollision;
import me.mss1r.siegeworks.registry.SiegeworksEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

public final class SiegeTerrainCollisionGameTests {
    public static final String NAMESPACE = StructureCollisionGameTests.NAMESPACE;

    private SiegeTerrainCollisionGameTests() {
    }

    @GameTest(template = "empty")
    public static void carriageRecoversShallowFloorOverlapAndFallsWhenSupportIsRemoved(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos slab = helper.absolutePos(new BlockPos(6, 5, 6));
        var gun = SiegeworksEntities.NAVAL_CANNON_ENTITY.get().create(level);
        for (BlockPos pos : BlockPos.betweenClosed(slab.offset(-1, 0, -1), slab.offset(1, 0, 1))) {
            level.setBlockAndUpdate(pos, Blocks.STONE_SLAB.defaultBlockState());
        }
        double surface = slab.getY() + 0.5D;
        gun.setPos(slab.getX() + 0.5D, surface - 0.006D, slab.getZ() + 0.5D);
        gun.setOnGround(true);
        level.addFreshEntity(gun);
        helper.runAfterDelay(5, () -> {
            helper.assertTrue(Math.abs(gun.getY() - surface) < 1.0E-7D && gun.onGround(),
                    "Shallow floor overlap was not resolved: feet " + gun.getY() + ", slab " + surface);
            for (BlockPos pos : BlockPos.betweenClosed(slab.offset(-1, 0, -1), slab.offset(1, 0, 1))) {
                level.removeBlock(pos, false);
            }
        });
        helper.runAfterDelay(10, () -> {
            helper.assertTrue(gun.getY() < surface - 0.3D, "The carriage kept support over empty space");
            gun.discard();
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void shallowOverlapCannotLiftCarriageThroughCeiling(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos path = helper.absolutePos(new BlockPos(6, 5, 6));
        level.setBlockAndUpdate(path, Blocks.DIRT_PATH.defaultBlockState());
        BlockPos ceiling = path.above(2);
        level.setBlockAndUpdate(ceiling, Blocks.STONE.defaultBlockState());
        var gun = SiegeworksEntities.NAVAL_CANNON_ENTITY.get().create(level);
        double top = path.getY() + 15.0D / 16.0D;
        double start = top - 0.09375D;
        gun.setPos(path.getX() + 0.5D, start, path.getZ() + 0.5D);
        level.addFreshEntity(gun);
        helper.runAfterDelay(5, () -> {
            helper.assertTrue(gun.getY() >= start - 1.0E-7D && gun.getBoundingBox().maxY <= ceiling.getY() + 1.0E-7D,
                    "Pinned carriage sank into the floor or crossed its ceiling: " + gun.getBoundingBox());
            level.removeBlock(ceiling, false);
        });
        helper.runAfterDelay(10, () -> {
            helper.assertTrue(Math.abs(gun.getY() - top) < 1.0E-7D && gun.onGround(),
                    "Carriage did not recover after the ceiling was removed");
            gun.discard();
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void pistonCannotForceCarriageIntoWallOrFloor(GameTestHelper helper) {
        var level = helper.getLevel();
        BlockPos wall = helper.absolutePos(new BlockPos(6, 2, 9));
        for (BlockPos pos : BlockPos.betweenClosed(wall.offset(-2, -1, -8), wall.offset(2, -1, 0))) {
            level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        }
        for (BlockPos pos : BlockPos.betweenClosed(wall.offset(-2, 0, 0), wall.offset(2, 2, 0))) {
            level.setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
        }
        var gun = SiegeworksEntities.NAVAL_CANNON_ENTITY.get().create(level);
        gun.setPos(Vec3.atBottomCenterOf(wall).add(0, 0, -3));
        gun.applyYaw(0);
        var groups = gun.solidCollisionGroups();
        AABB bounds = StructureCollisionResolver.worldBounds(gun.collisionTransform(), groups);
        gun.setPos(gun.position().add(0, 0, wall.getZ() - 0.05D - bounds.maxZ));
        level.addFreshEntity(gun);
        gun.setOnGround(true);
        double start = gun.getZ();
        var second = SiegeworksEntities.NAVAL_CANNON_ENTITY.get().create(level);
        second.applyYaw(0);
        double clearance = bounds.getZsize() + 0.25D;
        second.setPos(gun.position().add(0, 0, -clearance));
        level.addFreshEntity(second);
        second.setOnGround(true);
        helper.onEachTick(() -> {
            gun.move(MoverType.PISTON, new Vec3(0, 0, 0.35D));
            second.move(MoverType.PISTON, new Vec3(0, 0, 0.35D));
            helper.assertTrue(gun.getZ() <= start + 0.051D && gun.getY() >= wall.getY() - 1.0E-7D,
                    "External pressure forced the carriage into terrain: " + gun.position());
            var contact = StructureCollisionResolver.resolveStructures(gun.collisionTransform(), gun.solidCollisionGroups(),
                    second.collisionTransform(), second.solidCollisionGroups(), Vec3.ZERO);
            helper.assertTrue(contact.pushOut().lengthSqr() < 1.0E-8D && second.getY() >= wall.getY() - 1.0E-7D,
                    "Carriage contact at tick " + gun.tickCount + ": front=" + gun.position()
                            + ", rear=" + second.position() + ", floor=" + wall.getY() + ", separation=" + contact.pushOut());
            if (gun.tickCount >= 15) {
                helper.assertTrue(gun.getZ() > start + 0.01D, "Carriage could not approach the wall");
                helper.assertTrue(second.getZ() > start - clearance + 0.20D, "Following carriage stopped short");
                gun.discard();
                second.discard();
                helper.succeed();
            }
        });
    }

    @GameTest(template = "empty")
    public static void anIntersectingPoseMustImproveBeforeItIsAccepted(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        AbstractSiegeEntity siege = SiegeworksEntities.ARCBALLISTA_ENTITY.get().create(level);
        helper.assertTrue(siege != null, "Failed to create terrain-collision test machine");
        BlockPos origin = helper.absolutePos(BlockPos.ZERO);
        siege.setPos(origin.getX() + 8.0D, origin.getY() + 4.0D, origin.getZ() + 8.0D);
        level.addFreshEntity(siege);

        StructureTransform pose = siege.collisionTransform();
        List<CollisionGroup> groups = siege.solidCollisionGroups();
        AABB bounds = StructureCollisionResolver.worldBounds(pose, groups);
        helper.assertTrue(bounds != null && !groups.isEmpty(), "Test machine has no solid model geometry");

        BlockPos obstacle = null;
        int minY = Math.max((int) Math.floor(bounds.minY), (int) Math.floor(siege.getY() + 1.0D));
        for (BlockPos candidate : BlockPos.betweenClosed(
                (int) Math.floor(bounds.minX), minY, (int) Math.floor(bounds.minZ),
                (int) Math.floor(bounds.maxX), (int) Math.floor(bounds.maxY),
                (int) Math.floor(bounds.maxZ))) {
            if (StructureCollisionResolver.intersects(pose, groups, new AABB(candidate), 0.0D)) {
                obstacle = candidate.immutable();
                break;
            }
        }
        helper.assertTrue(obstacle != null, "Could not find a block occupied by the machine geometry");
        level.setBlockAndUpdate(obstacle, Blocks.STONE.defaultBlockState());

        helper.assertTrue(!SiegeTerrainCollision.canOccupy(siege, pose, pose),
                "A pose with unchanged terrain penetration was accepted as an escape");
        helper.succeed();
    }
}
