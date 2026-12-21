package me.mss1r.siegeworks.particle;

import me.mss1r.axiomata.ballistics.profile.ImpactMaterialProfile;
import me.mss1r.axiomata.ballistics.ProjectileCombat;
import me.mss1r.axiomata.ballistics.ProjectileSweep;
import me.mss1r.axiomata.ballistics.profile.EntityMaterials;
import me.mss1r.siegeworks.gameplay.ballistics.Ricochet;
import me.mss1r.axiomata.ballistics.particle.ParticleEffects;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

public final class ImpactDust {
    private ImpactDust() {}

    public static void onStructure(ServerLevel level, EntityHitResult hit, Vec3 incoming, float size) {
        Vec3 point = hit.getLocation();
        Vec3 normal = incoming.normalize().reverse();
        ImpactMaterialProfile material;
        if (hit instanceof ProjectileSweep.PartHit part) {
            material = part.material;
            if (part.face.normal().lengthSqr() > 0) normal = part.face.normal();
        } else {
            material = EntityMaterials.resolve(hit.getEntity(), "", point);
        }
        var surface = material == null ? null : Ricochet.surface(material);
        if (surface == null) {
            if (ProjectileCombat.livingTarget(hit.getEntity()) != null) return;
            // We know where it struck, but not what broke off.
            Vec3 at = point.add(normal.scale(.12));
            int count = Math.max(2, Math.round(size * 12));
            double range = size < .7f ? 72 : 160;
            for (var player : level.players()) {
                if (player.distanceToSqr(at) <= range * range) {
                    level.sendParticles(player, ParticleTypes.CRIT, true, at.x, at.y, at.z,
                            count, .16, .16, .16, .65);
                }
            }
            return;
        }
        // Keep the splinters, but save the full dust plume for a wall breaking up.
        ParticleEffects.impactDust(level, point, normal, representative(surface), Math.min(size, .7f), false);
    }

    public static BlockState appearance(BlockState state, Ricochet.Surface override) {
        // Keep the block's own tint unless the pack explicitly changed its material.
        return override == null || override == Ricochet.inferred(state) ? state : representative(override);
    }

    public static BlockState representative(Ricochet.Surface surface) {
        return (switch (surface) {
            case METAL -> Blocks.IRON_BLOCK;
            case WOOD -> Blocks.OAK_PLANKS;
            case SOFT -> Blocks.DIRT;
            case STONE -> Blocks.STONE;
        }).defaultBlockState();
    }
}
