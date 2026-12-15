package me.mss1r.siegeworks.gametest;

import me.mss1r.axiomata.ballistics.FragmentFlight;
import me.mss1r.axiomata.ballistics.ImpactResolver;
import me.mss1r.axiomata.ballistics.DebrisPhysics;
import me.mss1r.axiomata.ballistics.profile.ImpactMaterialProfile;
import me.mss1r.axiomata.ballistics.profile.BlockMaterialCatalog;
import me.mss1r.axiomata.ballistics.particle.ParticleSet;
import me.mss1r.axiomata.ballistics.ProtectedBlockAccess;
import me.mss1r.siegeworks.gameplay.ballistics.SiegeBallisticsEnvironment;
import me.mss1r.siegeworks.gameplay.ballistics.ProjectileImpacts;
import me.mss1r.siegeworks.data.profile.BlockMaterialProfiles;
import me.mss1r.siegeworks.particle.SiegeworksParticles;
import me.mss1r.axiomata.ballistics.damage.StructuralDamageSystem;
import me.mss1r.axiomata.ballistics.damage.StructureDamage;
import me.mss1r.siegeworks.config.SiegeBlockDamage;
import me.mss1r.siegeworks.config.SiegeworksServerConfig;
import me.mss1r.siegeworks.entity.projectile.CannonProjectile;
import me.mss1r.siegeworks.registry.SiegeworksEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class FragmentCalibrationGameTests {
    private FragmentCalibrationGameTests() {}

    @GameTest(template = "empty", batch = "fragment_quota_regression")
    public static void fineFragmentsIgnoreDebrisQuota(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos wall = helper.absolutePos(new BlockPos(6, 48, 6));
        Vec3 contact = new Vec3(wall.getX() + .5, wall.getY() + .5, wall.getZ());
        SiegeBlockDamage previous = SiegeworksServerConfig.getBlockDamage();
        double[] reference = null;
        try {
            SiegeworksServerConfig.setBlockDamage(SiegeBlockDamage.EVERYWHERE);
            for (int mode = 0; mode < 3; mode++) {
                int quota = mode == 0 ? 512 : mode == 1 ? 0 : 1;
                var debris = new DebrisPhysics("siegeworks", SiegeBallisticsEnvironment.BLOCKS, () -> true, () -> quota);
                var resolver = new ImpactResolver(new ImpactResolver.Environment() {
                    @Override public BlockMaterialCatalog materials() { return BlockMaterialProfiles.MATERIALS; }
                    @Override public double stoneFractureEnergy() { return SiegeworksServerConfig.getStoneFractureEnergy(); }
                    @Override public boolean projectileProof(BlockState state) { return state.is(ProjectileImpacts.PROJECTILE_PROOF); }
                    @Override public ProtectedBlockAccess blocks() { return SiegeBallisticsEnvironment.BLOCKS; }
                    @Override public DebrisPhysics debris() { return debris; }
                    @Override public ParticleSet particles() { return SiegeworksParticles.SET; }
                });
                FragmentFlight.clear();
                level.setBlock(wall, Blocks.AIR.defaultBlockState(), 2); StructuralDamageSystem.tick(level);
                if (mode == 2) {
                    BlockPos dummy = wall.offset(8, 0, 0);
                    level.setBlock(dummy, Blocks.STONE.defaultBlockState(), 2);
                    helper.assertTrue(debris.launchDestroyedBlock(level, dummy, Vec3.atCenterOf(dummy), new Vec3(0, 0, -1), 2, null),
                            "Could not pre-fill the coarse debris quota");
                    removeDebris(level, wall);
                }
                level.random.setSeed(1701);
                var target = new Infantry(level);
                target.setNoGravity(true); target.setNoAi(true); target.getAttribute(Attributes.ARMOR).setBaseValue(0);
                target.setPos(contact.x, contact.y - 1, contact.z - 1.3); level.addFreshEntity(target);
                var shot = new Probe(level, resolver);
                try {
                    BlockState state = Blocks.OAK_PLANKS.defaultBlockState();
                    level.setBlock(wall, state, 2);
                    var matter = resolver.material(level, wall, state);
                    double energy = shot.wall(wall, contact);
                    var physical = BlockMaterialProfiles.forState(state).flatMap(profile -> profile.impactMaterial())
                            .orElse(ImpactMaterialProfile.WOOD);
                    var split = me.mss1r.axiomata.ballistics.impact.SurfaceEjecta.release(
                            matter.volume() * matter.matter(), energy, physical.fragmentation());
                    int traces = FragmentFlight.activeTrajectories(level);
                    helper.assertTrue(traces > 0, "The quota regression did not produce fine fragments");
                    var coarse = level.getEntities((Entity) null, new AABB(wall).inflate(20),
                            entity -> entity instanceof FallingBlockEntity && !entity.isRemoved());
                    helper.assertTrue(mode == 0 ? !coarse.isEmpty() : coarse.isEmpty(), "The coarse quota setup did not take effect");
                    for (Entity entity : coarse) {
                        double kinetic = .5 * split.coarseMassKg() * entity.getDeltaMovement().scale(20).lengthSqr();
                        helper.assertTrue(kinetic <= split.coarseEnergyBudgetJ() + 1e-6, "The coarse entity reused fine-fragment energy");
                    }
                    for (int tick = 0; tick < 110 && FragmentFlight.activeTrajectories(level) > 0; tick++) {
                        FragmentFlight.tick(level); target.setDeltaMovement(Vec3.ZERO);
                    }
                    double[] actual = {energy, split.fine().totalMassKg(), split.fine().kineticEnergyJ(), traces, target.damage};
                    if (reference == null) reference = actual;
                    else for (int i = 0; i < actual.length; i++) helper.assertTrue(Math.abs(actual[i] - reference[i]) < 1e-6,
                            "Coarse quota changed fine-fragment result " + i + ": " + actual[i] + " instead of " + reference[i]);
                } finally {
                    target.discard(); shot.discard(); FragmentFlight.clear();
                    level.setBlock(wall, Blocks.AIR.defaultBlockState(), 2); StructuralDamageSystem.tick(level); removeDebris(level, wall);
                }
            }
        } finally { SiegeworksServerConfig.setBlockDamage(previous); }
        helper.succeed();
    }

    private static void removeDebris(ServerLevel level, BlockPos at) {
        for (Entity entity : level.getEntities((Entity) null, new AABB(at).inflate(20), entity -> entity instanceof FallingBlockEntity))
            entity.discard();
    }

    private static final class Infantry extends Zombie {
        private double damage;

        Infantry(ServerLevel level) {
            super(EntityType.ZOMBIE, level);
        }

        @Override
        public boolean hurt(DamageSource source, float amount) {
            if (source.is(StructureDamage.FRAGMENTS)) damage += amount;
            return true;
        }
    }

    private static final class Probe extends CannonProjectile {
        private final ImpactResolver resolver;
        Probe(ServerLevel level, ImpactResolver resolver) { super(SiegeworksEntities.CANNON_BALL.get(), level); this.resolver = resolver; }
        @Override protected ImpactResolver impacts() { return resolver != null ? resolver : super.impacts(); }
        double wall(BlockPos pos, Vec3 contact) {
            setBaseDamage(220); setReferenceSpeed(300); setDeltaMovement(0, 0, 15); setPos(contact.add(0, 0, -.001)); reachBlocksAs(null);
            var drive = driveInto((ServerLevel) level(), new BlockHitResult(contact, Direction.NORTH, pos, false));
            if (!drive.passedThrough()) arrive((ServerLevel) level(), drive.position(), drive.speed());
            double remainingSpeed = drive.passedThrough() ? drive.speed() * 20 : 0;
            return .5 * getPhysicsProfile().mass() * (300 * 300 - remainingSpeed * remainingSpeed);
        }
    }
}
