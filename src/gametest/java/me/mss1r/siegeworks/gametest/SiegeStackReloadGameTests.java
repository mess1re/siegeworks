package me.mss1r.siegeworks.gametest;

import me.mss1r.axiomata.collision.StructureCollisionResolver;
import me.mss1r.siegeworks.entity.base.AbstractSiegeEntity;
import me.mss1r.siegeworks.registry.SiegeworksEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Save/load complete entities in both insertion orders, retaining real movement and collision ticks. */
public final class SiegeStackReloadGameTests {
    public static final String NAMESPACE = "siegeworks_stack_regression";

    @GameTest(template = "empty", timeoutTicks = 210, batch = "stack_reload_tower")
    public static void aCrossbowOnATowerKeepsItsSavedFooting(GameTestHelper helper) {
        checkStack(helper, SiegeworksEntities.SIEGE_TOWER_ENTITY.get(),
                SiegeworksEntities.TOWER_CROSSBOW_ENTITY.get(), 90);
    }

    @GameTest(template = "empty", timeoutTicks = 210, batch = "stack_reload_guns")
    public static void oneGunOnAnotherDoesNotPushItsBaseIntoTheGround(GameTestHelper helper) {
        checkStack(helper, SiegeworksEntities.CULVERIN_ENTITY.get(),
                SiegeworksEntities.CULVERIN_ENTITY.get(), 37);
    }

    @GameTest(template = "empty", timeoutTicks = 100, batch = "stack_overload")
    public static void edgeLoadDamagesSupportUntilRolledOff(GameTestHelper helper) {
        for (int x = 0; x < 20; x++) for (int z = 0; z < 20; z++)
            helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        var base = SiegeworksEntities.MANTLET_ENTITY.get().create(helper.getLevel());
        var load = SiegeworksEntities.CULVERIN_ENTITY.get().create(helper.getLevel());
        Vec3 at = helper.absoluteVec(new Vec3(10, 2, 10));
        base.setPos(at);
        helper.getLevel().addFreshEntity(base);
        helper.runAfterDelay(10, () -> {
            var bounds = StructureCollisionResolver.worldBounds(base, base.solidCollisionGroups());
            // Center lies outside the base footprint, but one wheel still overlaps it.
            load.applyYaw(0);
            load.setPos(bounds.maxX + .05, bounds.maxY + 1, bounds.getCenter().z);
            var fall = StructureCollisionResolver.resolveStructureMovement(load.collisionTransform(),
                    me.mss1r.axiomata.collision.StructureGeometry.supportContact(load),
                    base.collisionTransform(), base.solidCollisionGroups(), new Vec3(0, -4, 0));
            helper.assertTrue(fall.isSupported(), "Wheel missed the edge of the mantlet");
            load.setPos(load.position().add(fall.allowed()));
            helper.getLevel().addFreshEntity(load);
        });
        helper.runAfterDelay(40, () -> {
            helper.assertTrue(me.mss1r.axiomata.collision.StructureLoad.supportedMassKg(base) == 790,
                    "Expected the full culverin mass at the edge");
            helper.assertTrue(base.getHealth() < base.getMaxHealth() && base.isAlive(), "Overload should deal gradual damage");
            load.setPos(at.add(8, 0, 0));
        });
        helper.runAfterDelay(62, () -> {
            float health = base.getHealth();
            helper.assertTrue(me.mss1r.axiomata.collision.StructureLoad.supportedMassKg(base) == 0, "Released load remained");
            helper.runAfterDelay(21, () -> {
                helper.assertTrue(base.getHealth() == health, "Unloaded base still taking damage");
                helper.succeed();
            });
        });
    }

    private static void checkStack(GameTestHelper helper, EntityType<? extends AbstractSiegeEntity> baseType,
                                   EntityType<? extends AbstractSiegeEntity> cargoType, float yaw) {
        for (int x = 0; x < 24; x++) for (int z = 0; z < 24; z++)
            helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
        Vec3 origin = helper.absoluteVec(new Vec3(10.5, 2, 10.5));
        AbstractSiegeEntity[] pair = {baseType.create(helper.getLevel()), null};
        // This test isolates carrying and reload, including a load above the structural rating.
        if (baseType == cargoType) pair[0].setInvulnerable(true);
        pair[0].setPos(origin.x, origin.y, origin.z);
        pair[0].applyYaw(yaw);
        helper.getLevel().addFreshEntity(pair[0]);
        double[] heights = new double[2];
        CompoundTag[] saved = new CompoundTag[2];
        helper.runAfterDelay(25, () -> {
            Vec3 rayStart = pair[0].position().add(0, 30, 0);
            Vec3 surface = StructureCollisionResolver.clipSegment(pair[0], rayStart, pair[0].position())
                    .orElseThrow(() -> new AssertionError("No supporting surface on the base machine"));
            pair[1] = cargoType.create(helper.getLevel());
            // Place the whole rotated footprint, just as the deployment item does.
            var pose = me.mss1r.axiomata.collision.StructurePlacement.findOnTop(pair[1], pair[0],
                    surface.x, surface.z, yaw - 60).orElseThrow().transform();
            pair[1].setPos(pose.x(), pose.y(), pose.z());
            pair[1].applyYaw(yaw - 60);
            helper.getLevel().addFreshEntity(pair[1]);
        });
        for (int cycle = 0; cycle < 2; cycle++) {
            int at = 65 + cycle * 60;
            boolean cargoFirst = cycle == 0;
            helper.runAfterDelay(at, () -> {
                if (cargoFirst) {
                    helper.assertTrue(me.mss1r.axiomata.collision.StructureLoad.supportedMassKg(pair[0]) > 0,
                            "Initial load was not standing on its support");
                    heights[0] = pair[0].getY();
                    heights[1] = pair[1].getY();
                    helper.assertTrue(Math.abs(heights[0] - origin.y) < .001,
                            "The lower engine sank before saving: " + heights[0] + " vs " + origin.y);
                }
                for (int i = 0; i < pair.length; i++) {
                    saved[i] = pair[i].saveWithoutId(new CompoundTag());
                    pair[i].discard();
                }
            });
            helper.runAfterDelay(at + 2, () -> {
                pair[0] = baseType.create(helper.getLevel());
                pair[1] = cargoType.create(helper.getLevel());
                for (int i = 0; i < pair.length; i++) pair[i].load(saved[i]);
                helper.getLevel().addFreshEntity(pair[cargoFirst ? 1 : 0]);
                helper.getLevel().addFreshEntity(pair[cargoFirst ? 0 : 1]);
            });
            helper.runAfterDelay(at + 50, () -> {
                helper.assertTrue(Math.abs(pair[0].getY() - heights[0]) < .001,
                        "Reload sank the base: " + heights[0] + " -> " + pair[0].getY());
                helper.assertTrue(Math.abs(pair[1].getY() - heights[1]) < .01,
                        "Reload lost cargo support: " + heights[1] + " -> " + pair[1].getY());
                if (!cargoFirst) {
                    for (AbstractSiegeEntity engine : pair) engine.discard();
                    helper.succeed();
                }
            });
        }
    }
}
