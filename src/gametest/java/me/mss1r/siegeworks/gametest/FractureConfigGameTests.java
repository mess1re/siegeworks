package me.mss1r.siegeworks.gametest;

import me.mss1r.axiomata.ballistics.ProtectedBlockAccess;
import me.mss1r.axiomata.ballistics.profile.ProjectilePhysicsProfile;
import me.mss1r.siegeworks.data.profile.SiegeProfileCatalogs;
import me.mss1r.siegeworks.gameplay.ballistics.ProjectileImpacts;
import me.mss1r.axiomata.ballistics.damage.StructuralDamageSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import me.mss1r.siegeworks.Siegeworks;
import me.mss1r.siegeworks.config.SiegeworksServerConfig;
import me.mss1r.siegeworks.platform.MinecraftVersionCompat;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
//? if <1.21 {
/*import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
*///?} else {
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
//?}

@GameTestHolder(FractureConfigGameTests.NAMESPACE)
@PrefixGameTestTemplate(false)
public final class FractureConfigGameTests {
    private static final int HALF_WIDTH = 7;
    public static final String NAMESPACE = Siegeworks.MOD_ID + "_fracture";

    private FractureConfigGameTests() {
    }

    @GameTest(template = "empty", timeoutTicks = 40, batch = "fracture_config")
    public static void higherFractureEnergyNeedsMoreHits(GameTestHelper helper) {
        double before = SiegeworksServerConfig.getStoneFractureEnergy();
        ProtectedBlockAccess.Policy damageBefore = SiegeworksServerConfig.getBlockDamage();
        var ball = MinecraftVersionCompat.id(Siegeworks.MOD_ID, "cannon_ball");
        try {
            SiegeworksServerConfig.setBlockDamage(ProtectedBlockAccess.Policy.EVERYWHERE);
            int[] hits = new int[3];
            double[] energies = {25_000.0D, 50_000.0D, 100_000.0D};
            for (int index = 0; index < energies.length; index++) {
                SiegeworksServerConfig.setStoneFractureEnergy(energies[index]);
                helper.getLevel().random.setSeed(7L);
                hits[index] = shotsToBreach(helper, ball, 300.0D, 6);
            }
            helper.assertTrue(hits[0] > 0 && hits[0] < hits[1] && hits[1] < hits[2],
                    "Raising fracture energy did not raise the hits needed: "
                            + hits[0] + ", " + hits[1] + ", " + hits[2]);
        } finally {
            SiegeworksServerConfig.setStoneFractureEnergy(before);
            SiegeworksServerConfig.setBlockDamage(damageBefore);
        }
        helper.succeed();
    }

    private static int shotsToBreach(GameTestHelper helper, ResourceLocation profileId, double speed, int thickness) {
        ServerLevel level = helper.getLevel();
        BlockPos face = helper.absolutePos(new BlockPos(HALF_WIDTH + 2, 1, 4));
        for (BlockPos pos : BlockPos.betweenClosed(face.offset(-HALF_WIDTH - 2, 0, -4),
                face.offset(HALF_WIDTH + 2, 12, thickness + 4))) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 2);
        }
        StructuralDamageSystem.tick(level);
        for (BlockPos pos : BlockPos.betweenClosed(face.offset(-HALF_WIDTH, 0, 0),
                face.offset(HALF_WIDTH, 8, thickness - 1))) {
            level.setBlock(pos, Blocks.STONE.defaultBlockState(), 2);
        }
        ProjectilePhysicsProfile physics = SiegeProfileCatalogs.PROJECTILES.get(profileId);
        double diameter = physics.diameter().orElse(0.5D);
        java.util.Random scatter = new java.util.Random(7L);
        int shots = -1;
        for (int shot = 1; shot <= 300 && shots < 0; shot++) {
            // Aim at whichever of the six breach blocks has the most wall left behind it, plus scatter.
            int cell = 0;
            int mostWall = -1;
            for (int candidate = 0; candidate < 6; candidate++) {
                int wall = 0;
                for (int z = 0; z < thickness; z++) {
                    if (!level.getBlockState(face.offset(candidate % 2, 3 + candidate / 2, z)).isAir()) {
                        wall++;
                    }
                }
                if (wall > mostWall) {
                    mostWall = wall;
                    cell = candidate;
                }
            }
            double x = face.getX() + 0.5D + cell % 2 + (scatter.nextDouble() - 0.5D) * 0.3D;
            double y = face.getY() + 3.5D + cell / 2 + (scatter.nextDouble() - 0.5D) * 0.3D;
            BlockPos struck = null;
            for (int z = 0; z < thickness && struck == null; z++) {
                BlockPos pos = BlockPos.containing(x, y, face.getZ() + z);
                if (!level.getBlockState(pos).isAir()) {
                    struck = pos;
                }
            }
            if (struck != null) {
                ProjectileImpacts.Drive drive = ProjectileImpacts.drive(level, physics, diameter,
                        new Vec3(x, y, struck.getZ()), struck, new Vec3(0.0D, 0.0D, speed), null);
                if (!drive.passedThrough()) {
                    ProjectileImpacts.stop(level, drive.mouth(), drive.face(), new Vec3(0.0D, 0.0D, 1.0D),
                            physics, drive.speed(), diameter, null);
                }
            }
            int through = 0;
            for (int dx = -HALF_WIDTH; dx <= HALF_WIDTH; dx++) {
                for (int dy = 0; dy <= 8; dy++) {
                    boolean open = true;
                    for (int z = 0; z < thickness && open; z++) {
                        open = level.getBlockState(face.offset(dx, dy, z)).isAir();
                    }
                    if (open) {
                        through++;
                    }
                }
            }
            if (through >= 6) {
                shots = shot;
            }
        }
        level.getEntitiesOfClass(FallingBlockEntity.class,
                        new AABB(Vec3.atLowerCornerOf(face), Vec3.atLowerCornerOf(face)).inflate(20.0D))
                .forEach(FallingBlockEntity::discard);
        return shots;
    }
}
