package me.mss1r.siegeworks.gametest;

import dev.architectury.platform.Platform;
import me.mss1r.axiomata.ballistics.ImpactSource;
import me.mss1r.axiomata.ballistics.ProjectileImpulses;
import me.mss1r.siegeworks.entity.projectile.CannonProjectile;
import me.mss1r.siegeworks.registry.SiegeworksEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class ImpactImpulseGameTests {
    @GameTest(template = "empty")
    public static void realCannonImpactPushesNearbyWithoutExplosiveDamage(GameTestHelper helper) {
        BlockPos block = helper.absolutePos(new BlockPos(5, 2, 5));
        helper.getLevel().setBlock(block, Blocks.STONE.defaultBlockState(), 3);
        Vec3 at = new Vec3(block.getX(), block.getY() + .5, block.getZ() + .5);
        Zombie target = target(helper, at.add(-.7, -.5, 0));
        float health = target.getHealth();
        var shot = new CannonProbe(helper.getLevel());
        shot.setPos(at.add(-1, 0, 0));
        shot.setDeltaMovement(11, 0, 0);
        shot.hitBlock(new BlockHitResult(at, Direction.WEST, block, false));
        helper.assertTrue(target.getHealth() == health, "Surface impulse inflicted damage on a nearby mob");
        helper.assertTrue(target.getDeltaMovement().lengthSqr() > .001 || ragdolled(target), "Heavy impact did not move its neighbor");
        if (Platform.isModLoaded("visceral") || Platform.isModLoaded("sable_player_ragdoll"))
            helper.assertTrue(ragdolled(target), "Installed ragdoll mod did not receive the physical impact");
        target.discard(); shot.discard(); helper.succeed();
    }

    @GameTest(template = "empty")
    public static void wallsAndTargetPolicyProtectNeighbors(GameTestHelper helper) {
        Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(3, 2, 3)));
        Zombie exposed = target(helper, at.add(1, 0, -1));
        Zombie ally = target(helper, at.add(1, 0, 1));
        Zombie sheltered = target(helper, at.add(3, 0, 0));
        for (BlockPos pos : BlockPos.betweenClosed(BlockPos.containing(at).offset(2, -1, -2), BlockPos.containing(at).offset(2, 4, 2)))
            helper.getLevel().setBlock(pos, Blocks.STONE.defaultBlockState(), 3);
        var source = new ImpactSource(null, null, false, t -> t != ally, (t, amount) -> {
            throw new AssertionError("Impulse attempted to hurt an entity");
        });
        ProjectileImpulses.surface(helper.getLevel(), at, new Vec3(1, 0, 0), source, 200_000, 2000);
        helper.assertTrue(exposed.getDeltaMovement().lengthSqr() > 0 || ragdolled(exposed), "Exposed target did not react");
        helper.assertTrue(ally.getDeltaMovement().lengthSqr() == 0 && !ragdolled(ally), "Target policy was bypassed");
        helper.assertTrue(sheltered.getDeltaMovement().lengthSqr() == 0 && !ragdolled(sheltered), "Impulse passed through a stone wall");
        exposed.discard(); ally.discard(); sheltered.discard(); helper.succeed();
    }

    @GameTest(template = "empty")
    public static void lightImpactsHaveNoRadialShove(GameTestHelper helper) {
        Vec3 at = Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(3, 2, 3)));
        Zombie target = target(helper, at.add(1, 0, 0));
        ProjectileImpulses.surface(helper.getLevel(), at, new Vec3(1, 0, 0),
                ImpactSource.environmental(helper.getLevel(), null), 2400, 12);
        helper.assertTrue(target.getDeltaMovement().lengthSqr() == 0 && !ragdolled(target), "A light projectile created a radial impulse");
        target.discard(); helper.succeed();
    }

    private static Zombie target(GameTestHelper helper, Vec3 at) {
        Zombie target = EntityType.ZOMBIE.create(helper.getLevel());
        target.setPos(at);
        helper.getLevel().setBlock(BlockPos.containing(at).below(), Blocks.STONE.defaultBlockState(), 3);
        target.setOnGround(true);
        helper.getLevel().addFreshEntity(target);
        return target;
    }

    private static boolean ragdolled(Zombie target) {
        try {
            if (Platform.isModLoaded("visceral")) return (boolean) Class.forName("dev.tomer.visceral.hit.Knockdowns")
                    .getMethod("isDowned", net.minecraft.world.entity.Entity.class).invoke(null, target);
            if (Platform.isModLoaded("sable_player_ragdoll")) return (boolean) Class.forName("dev.leo.sableplayerragdoll.api.RagdollAPI")
                    .getMethod("isMobRagdolled", net.minecraft.world.entity.LivingEntity.class).invoke(null, target);
            return false;
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    private static final class CannonProbe extends CannonProjectile {
        CannonProbe(ServerLevel level) { super(SiegeworksEntities.CANNON_BALL.get(), level); }
        void hitBlock(BlockHitResult hit) { onHitBlock(hit); }
    }
}
