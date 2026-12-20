package me.mss1r.siegeworks.particle;

import me.mss1r.axiomata.ballistics.profile.ImpactMaterialProfile;
import me.mss1r.axiomata.ballistics.ProjectileSweep;
import me.mss1r.axiomata.ballistics.profile.EntityMaterials;
import me.mss1r.siegeworks.gameplay.ballistics.Ricochet;
import me.mss1r.axiomata.ballistics.particle.ParticleEffects;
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
        if (material == null) return;
        var surface = Ricochet.surface(material);
        if (surface != null) ParticleEffects.impactDust(level, point, normal, representative(surface), size, false);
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
