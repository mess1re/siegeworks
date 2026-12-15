package me.mss1r.siegeworks.gametest;

import java.util.List;
import me.mss1r.axiomata.ballistics.profile.EntityMaterials;
import me.mss1r.siegeworks.entity.base.AbstractSiegeEntity;
import me.mss1r.axiomata.ballistics.ProjectileContactTarget;
import me.mss1r.axiomata.ballistics.profile.ProjectilePhysicsProfile;
import me.mss1r.axiomata.collision.CollidableStructure;
import me.mss1r.axiomata.collision.CollisionGroup;
import me.mss1r.axiomata.collision.CollisionPart;
import me.mss1r.axiomata.collision.CollisionShape;
import me.mss1r.axiomata.collision.StructureTransform;
import me.mss1r.siegeworks.Siegeworks;
import me.mss1r.siegeworks.api.SiegeBallistics;
import me.mss1r.siegeworks.api.SiegeEvents;
import me.mss1r.siegeworks.config.SiegeBlockDamage;
import me.mss1r.siegeworks.config.SiegeworksServerConfig;
import me.mss1r.siegeworks.data.profile.SiegeProfileCatalogs;
import me.mss1r.siegeworks.entity.projectile.GiantCannonProjectile;
import me.mss1r.siegeworks.entity.projectile.SingijeonProjectile;
import me.mss1r.siegeworks.entity.siege.MantletEntity;
import me.mss1r.siegeworks.entity.siege.MonsMegEntity;
import me.mss1r.siegeworks.registry.SiegeworksEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.vehicle.Minecart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;


public final class ShotFlightGameTests {
    private static final int SCREEN = 12;

    @GameTest(template = "empty")
    public static void ricochetMaterialsMatchMachineGroups(GameTestHelper helper) {
        List<EntityType<? extends AbstractSiegeEntity>> engines = List.of(
                SiegeworksEntities.ARCBALLISTA_ENTITY.get(),
                SiegeworksEntities.BATTERING_RAM_ENTITY.get(),
                SiegeworksEntities.CARGO_WAGON_ENTITY.get(),
                SiegeworksEntities.CULVERIN_ENTITY.get(),
                SiegeworksEntities.HWACHA_ENTITY.get(),
                SiegeworksEntities.MANTLET_ENTITY.get(),
                SiegeworksEntities.MONS_MEG_ENTITY.get(),
                SiegeworksEntities.NAVAL_CANNON_ENTITY.get(),
                SiegeworksEntities.ONAGER_ENTITY.get(),
                SiegeworksEntities.SERPENTINE_ENTITY.get(),
                SiegeworksEntities.SIEGE_LADDER_ENTITY.get(),
                SiegeworksEntities.SIEGE_TOWER_ENTITY.get(),
                SiegeworksEntities.TOWER_CROSSBOW_ENTITY.get(),
                SiegeworksEntities.TREBUCHET_ENTITY.get());
        int metalGroups = 0;
        for (var type : engines) {
            var engine = type.create(helper.getLevel());
            for (var group : engine.collisionGroups()) {
                var material = EntityMaterials.resolve(engine, group.name(), engine.position());
                boolean metal = group.name().equals("cannon") || group.name().equals("fittings");
                if (metal) metalGroups++;
                helper.assertTrue(material != null && material.ricochetSurface().equals(metal ? "metal" : "wood"),
                        "Wrong material for " + type + "/" + group.name());
            }
            engine.discard();
        }
        helper.assertTrue(metalGroups == 5, "Expected four cannon groups and one set of fittings");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void ricochetDoesNotDamageHullTwice(GameTestHelper helper) {
        var world = helper.getLevel();
        class Hull extends Minecart implements CollidableStructure, ProjectileContactTarget {
            int contacts;
            Hull() { super(EntityType.MINECART, world); }
            @Override public List<CollisionGroup> collisionGroups() {
                var plank = CollisionPart.axisAligned(new AABB(-.1, 0, -2, .1, 2, 2));
                return List.of(CollisionGroup.fixed("hull", new CollisionShape(Vec3.ZERO, List.of(plank))));
            }
            @Override public StructureTransform collisionTransform() {
                return new StructureTransform(getX(), getY(), getZ(), 0);
            }
            @Override public StructureTransform previousCollisionTransform() { return collisionTransform(); }
            @Override public boolean hurtAtContact(DamageSource source, float amount, Vec3 point) {
                contacts++;
                return true;
            }
        }
        var hull = new Hull();
        hull.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(4, 3, 4))));
        world.addFreshEntity(hull);
        var bolt = SiegeworksEntities.ARCBALLISTA_BOLT_PROJECTILE.get().create(world);
        bolt.setPos(hull.position().add(.7, 1, -1.5));
        bolt.setDeltaMovement(-.5, 0, 3);
        bolt.tick();
        helper.assertTrue(!bolt.isRemoved() && bolt.getDeltaMovement().x > 0 && hull.contacts == 0,
                "Glancing contact was also handled as a direct hit");
        bolt.discard();
        var direct = SiegeworksEntities.CANNON_BALL.get().create(world);
        direct.setPos(hull.position().add(1.5, 1, 0));
        direct.setDeltaMovement(-2, 0, 0);
        direct.tick();
        helper.assertTrue(hull.contacts == 1 && direct.isRemoved(), "Direct hull hit count: " + hull.contacts);
        direct.discard();
        hull.discard();
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void ricochetShieldDoesNotAttachBolt(GameTestHelper helper) {
        var level = helper.getLevel();
        var target = EntityType.VILLAGER.create(level);
        target.setNoAi(true);
        target.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(4, 3, 4))));
        target.setNoGravity(true);
        target.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.SHIELD));
        target.startUsingItem(InteractionHand.OFF_HAND);
        for (int i = 0; i < 6; i++) target.tick();
        target.setYRot(0);
        target.setYHeadRot(0);
        target.setXRot(0);
        target.setDeltaMovement(Vec3.ZERO);
        helper.assertTrue(level.addFreshEntity(target), "Shield target was not spawned");
        helper.assertTrue(target.isBlocking(), "Expected an active shield");
        var bolt = SiegeworksEntities.ARCBALLISTA_BOLT_PROJECTILE.get().create(level);
        bolt.setBaseDamage(8);
        bolt.setReferenceSpeed(16);
        bolt.setPos(target.position().add(-.72, 1.1, .24));
        bolt.setDeltaMovement(.8, 0, -.16);
        float before = target.getHealth();
        bolt.tick();
        helper.assertTrue(!bolt.isRemoved() && !bolt.hasTargetAttachment() && bolt.getDeltaMovement().z > 0,
                "Shield did not turn the bolt: " + bolt.getDeltaMovement() + " removed=" + bolt.isRemoved()
                        + " blocking=" + target.isBlocking() + " hp=" + target.getHealth());
        helper.assertTrue(!target.isBlocking() && target.getHealth() == before, "Shield contact applied incorrectly");
        target.discard();
        bolt.discard();
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void ricochetRequiresArmorOnTheHitSlot(GameTestHelper helper) {
        var level = helper.getLevel();
        for (var item : List.of(Items.IRON_CHESTPLATE, Items.LEATHER_CHESTPLATE)) {
            var target = EntityType.VILLAGER.create(level);
            target.setNoAi(true);
            target.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(4, 3, 4))));
            target.setItemSlot(EquipmentSlot.CHEST, new ItemStack(item));
            level.addFreshEntity(target);
            var bolt = SiegeworksEntities.ARCBALLISTA_BOLT_PROJECTILE.get().create(level);
            bolt.setBaseDamage(8);
            bolt.setReferenceSpeed(14);
            bolt.setPos(target.position().add(.39, 1.1, -.68));
            bolt.setDeltaMovement(-.16, 0, .7);
            bolt.tick();
            boolean reflected = !bolt.isRemoved() && !bolt.hasTargetAttachment() && bolt.getDeltaMovement().x > 0;
            helper.assertTrue(reflected == (item == Items.IRON_CHESTPLATE),
                    "Unexpected contact with " + item + " motion " + bolt.getDeltaMovement());
            target.discard();
            bolt.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void ricochetBoltsLeaveTheFloor(GameTestHelper helper) {
        var level = helper.getLevel();
        var floor = helper.absolutePos(new BlockPos(2, 2, 2));
        for (int i = 0; i < 6; i++) level.setBlockAndUpdate(floor.south(i), Blocks.STONE.defaultBlockState());
        for (var type : List.of(SiegeworksEntities.ARCBALLISTA_BOLT_PROJECTILE.get(),
                SiegeworksEntities.TOWER_CROSSBOW_BOLT_PROJECTILE.get())) {
            var bolt = type.create(level);
            bolt.setPos(Vec3.atBottomCenterOf(floor).add(0, 1.25, 0));
            bolt.setDeltaMovement(0, -.5, 3);
            bolt.tick();
            helper.assertTrue(!bolt.isRemoved() && bolt.getDeltaMovement().y > 0 && bolt.getY() > floor.getY() + 1,
                    "Bolt stuck after turning: " + type);
            bolt.discard();
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void ricochetUsesRotatedMachineFace(GameTestHelper helper) {
        var level = helper.getLevel();
        var panel = new MantletEntity(SiegeworksEntities.MANTLET_ENTITY.get(), level) {
            @Override public List<CollisionGroup> collisionGroups() {
                var part = CollisionPart.axisAligned(new AABB(-.1, 0, -2, .1, 2, 2));
                return List.of(CollisionGroup.fixed("panel", new CollisionShape(Vec3.ZERO, List.of(part))));
            }
            @Override public boolean allowsProjectilePassage(Vec3 start, Vec3 end) { return false; }
        };
        panel.setPos(Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(4, 3, 4))));
        panel.setYRot(37);
        panel.yBodyRot = 37;
        level.addFreshEntity(panel);
        var transform = panel.collisionTransform();
        var shot = SiegeworksEntities.CANNON_BALL.get().create(level);
        var start = transform.toWorld(new Vec3(.7, 1, -1.5));
        shot.setPos(start);
        shot.setDeltaMovement(transform.toWorld(new Vec3(.2, 1, 1.5)).subtract(start));
        shot.tick();
        var local = transform.toLocal(shot.position());
        helper.assertTrue(!shot.isRemoved() && local.x > .45 && local.z > 0 && local.z < 1.5,
                "Wrong exit from panel: " + local + " motion " + shot.getDeltaMovement());
        shot.discard();
        panel.discard();
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void ricochetSpendsOnlyTheRestOfTheTick(GameTestHelper helper) {
        var level = helper.getLevel();
        var floor = helper.absolutePos(new BlockPos(2, 2, 2));
        for (int i = 0; i < 6; i++) level.setBlockAndUpdate(floor.south(i), Blocks.STONE.defaultBlockState());
        var shot = SiegeworksEntities.CANNON_BALL.get().create(level);
        Vec3 start = Vec3.atBottomCenterOf(floor).add(0, 1.25, 0);
        shot.setPos(start);
        shot.setDeltaMovement(0, -.5, 3);
        shot.tick();
        helper.assertTrue(!shot.isRemoved() && shot.getDeltaMovement().y > 0, "No rebound off the floor");
        double moved = shot.getZ() - start.z;
        helper.assertTrue(moved > 1.5 && moved < 3, "Wrong remaining distance " + moved);
        helper.assertTrue(shot.getY() > floor.getY() + 1, "Ended inside the floor");
        shot.discard();
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void ricochetCannotSkipTheNextWall(GameTestHelper helper) {
        var level = helper.getLevel();
        var floor = helper.absolutePos(new BlockPos(2, 2, 2));
        level.setBlockAndUpdate(floor.south(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(floor.south(2).above(), Blocks.BEDROCK.defaultBlockState());
        var shot = SiegeworksEntities.CANNON_BALL.get().create(level);
        shot.setPos(Vec3.atBottomCenterOf(floor).add(0, 1.20, 0));
        shot.setDeltaMovement(0, -.5, 3);
        var outcomes = new java.util.ArrayList<SiegeEvents.Outcome>();
        SiegeEvents.ImpactListener listener = contact -> {
            if (contact.projectile() == shot) outcomes.add(contact.outcome());
        };
        SiegeEvents.PROJECTILE_IMPACT.register(listener);
        try {
            shot.tick();
        } finally {
            SiegeEvents.PROJECTILE_IMPACT.unregister(listener);
        }
        helper.assertTrue(outcomes.equals(List.of(SiegeEvents.Outcome.RICOCHET, SiegeEvents.Outcome.STOPPED)),
                "Expected one event per contact: " + outcomes);
        helper.assertTrue(shot.isRemoved(), "Missed the wall after bouncing");
        shot.discard();
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void ricochetCanTouchTwoFacesInOneTick(GameTestHelper helper) {
        var level = helper.getLevel();
        var floor = helper.absolutePos(new BlockPos(3, 2, 2));
        for (int i = 0; i < 6; i++) {
            level.setBlockAndUpdate(floor.south(i), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(floor.south(i).west().above(), Blocks.IRON_BLOCK.defaultBlockState());
        }
        var shot = SiegeworksEntities.NAVAL_CANNON_BALL.get().create(level);
        shot.setPos(Vec3.atBottomCenterOf(floor).add(0, 1.24, 0));
        Vec3 incoming = new Vec3(-.8, -.8, 5);
        shot.setDeltaMovement(incoming);
        shot.tick();
        var after = shot.getDeltaMovement();
        helper.assertTrue(!shot.isRemoved() && after.x > 0 && after.y > 0, "Missed a face at the corner, velocity "
                + after + ", offset " + shot.position().subtract(Vec3.atBottomCenterOf(floor))
                + ", removed " + shot.isRemoved() + ", floor " + level.getBlockState(floor.south(2))
                + ", side " + level.getBlockState(floor.south(3).west().above()));
        helper.assertTrue(after.lengthSqr() < incoming.lengthSqr(), "Bounce added speed");
        shot.discard();
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void ricochetSkipsSoftCoverAndDirectHits(GameTestHelper helper) {
        var level = helper.getLevel();
        var floor = helper.absolutePos(new BlockPos(3, 2, 2));
        for (var block : java.util.List.of(Blocks.WHITE_WOOL, Blocks.STONE)) {
            level.setBlockAndUpdate(floor, block.defaultBlockState());
            var shot = SiegeworksEntities.CANNON_BALL.get().create(level);
            shot.setPos(Vec3.atBottomCenterOf(floor).add(0, 1.05, 0));
            shot.setDeltaMovement(0, -.5, block == Blocks.STONE ? 0 : 3);
            shot.tick();
            helper.assertTrue(shot.isRemoved(), "Unexpected bounce off " + block);
            shot.discard();
        }
        helper.succeed();
    }

    private ShotFlightGameTests() {
    }

    @GameTest(template = "siegeworks_migrations:empty")
    public static void singijeonFlightRanges(GameTestHelper helper) {
        double plain = reach(SingijeonProjectile.physics(false));
        double explosive = reach(SingijeonProjectile.physics(true));
        helper.assertTrue(plain >= 135.0D && plain <= 165.0D,
                "So-singijeon range at 45 degrees: " + Math.round(plain));
        helper.assertTrue(explosive >= 185.0D && explosive <= 215.0D,
                "Jung-singijeon range at 45 degrees: " + Math.round(explosive));
        helper.succeed();
    }

    /** The trebuchet throws a 100 kg stone 200 m, matching the reconstruction at Castelnaud. */
    @GameTest(template = "empty")
    public static void trebuchetThrowsAsFarAsCastelnaudsReconstruction(GameTestHelper helper) {
        // Release point: 25.65 blocks up, at 45 degrees.
        double trebuchet = SiegeBallistics.range(launchSpeed(SiegeworksEntities.TREBUCHET_ENTITY.get()), 45.0D,
                25.65D, air(SiegeworksEntities.TREBUCHET_PROJECTILE.get()));
        helper.assertTrue(trebuchet >= 185.0D && trebuchet <= 215.0D,
                "A trebuchet threw its stone " + Math.round(trebuchet) + " m, not about 200");
        helper.succeed();
    }

    /**
     * At 100 blocks the faster arcballista bolt takes about 1.5 degrees of elevation; the tower bolt about 2.
     */
    @GameTest(template = "empty")
    public static void boltsKeepAShallowArcAtAHundredBlocks(GameTestHelper helper) {
        for (EntityType<?>[] thrower : java.util.List.<EntityType<?>[]>of(
                new EntityType<?>[]{SiegeworksEntities.ARCBALLISTA_ENTITY.get(),
                        SiegeworksEntities.ARCBALLISTA_BOLT_PROJECTILE.get()},
                new EntityType<?>[]{SiegeworksEntities.TOWER_CROSSBOW_ENTITY.get(),
                        SiegeworksEntities.TOWER_CROSSBOW_BOLT_PROJECTILE.get()})) {
            double over = Math.abs(SiegeBallistics.calculateLowAnglePitch(Vec3.ZERO, new Vec3(0.0D, 0.0D, 100.0D),
                    launchSpeed(thrower[0]), air(thrower[1])));
            double expected = thrower[0] == SiegeworksEntities.ARCBALLISTA_ENTITY.get() ? 1.5D : 2.0D;
            helper.assertTrue(Math.abs(over - expected) <= 0.25D, thrower[0].toShortString() + " takes "
                    + String.format(java.util.Locale.ROOT, "%.2f", over) + " degrees at 100 blocks, not about " + expected);
        }
        helper.succeed();
    }

    private static double launchSpeed(EntityType<?> engine) {
        return SiegeProfileCatalogs.ENGINES.forEntity(engine).muzzleVelocity() / 20.0D;
    }

    private static SiegeBallistics.Flight air(EntityType<?> projectile) {
        ProjectilePhysicsProfile physics = SiegeProfileCatalogs.PROJECTILES.forEntity(projectile);
        return SiegeBallistics.Flight.ballistic(physics.airDrag(physics.diameterOf(projectile)));
    }

    private static double reach(ProjectilePhysicsProfile rocket) {
        return SiegeBallistics.range(SingijeonProjectile.launchSpeed(rocket), 45.0D, 0.0D,
                SingijeonProjectile.flight(rocket));
    }

    /**
     * A Mons Meg ball passes through a wall of leaves without being stopped by the debris. Own batch: the ball lands
     * sixty blocks past the test area.
     */
    @GameTest(template = "empty", timeoutTicks = 40, batch = "long_flight")
    public static void aShotFliesOnThroughTheLeavesItTears(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        // The gun has no owner, so block damage needs the EVERYWHERE rule.
        SiegeBlockDamage before = SiegeworksServerConfig.getBlockDamage();
        SiegeworksServerConfig.setBlockDamage(SiegeBlockDamage.EVERYWHERE);
        BlockPos origin = helper.absolutePos(new BlockPos(1, 2, 1));
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-3, -1, -2), origin.offset(3, 4, 60))) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
        }
        BlockState leaves = Blocks.OAK_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
        for (BlockPos pos : BlockPos.betweenClosed(origin.offset(-2, 0, SCREEN), origin.offset(2, 3, SCREEN))) {
            level.setBlock(pos, leaves, 2);
        }
        MonsMegEntity gun = SiegeworksEntities.MONS_MEG_ENTITY.get().create(level);
        gun.moveTo(origin.getX() + 0.5D, origin.getY(), origin.getZ() - 1.0D);
        level.addFreshEntity(gun);
        GiantCannonProjectile shot = new GiantCannonProjectile(SiegeworksEntities.GIANT_CANNON_BALL_PROJECTILE.get(),
                gun, level);
        shot.setPos(origin.getX() + 0.5D, origin.getY() + 1.5D, origin.getZ() + 0.5D);
        shot.setDeltaMovement(new Vec3(0.0D, 0.0D, 9.0D));
        level.addFreshEntity(shot);
        helper.runAfterDelay(6, () -> {
            try {
                helper.assertTrue(!shot.isRemoved() && shot.getZ() > origin.getZ() + SCREEN + 10.0D,
                        "The shot stopped at the leaves it tore through, at z " + (shot.getZ() - origin.getZ()));
            } finally {
                SiegeworksServerConfig.setBlockDamage(before);
                shot.discard();
                gun.discard();
            }
            helper.succeed();
        });
    }
}
