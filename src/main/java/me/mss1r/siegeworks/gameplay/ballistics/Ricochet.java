package me.mss1r.siegeworks.gameplay.ballistics;

import me.mss1r.axiomata.ballistics.profile.ImpactMaterialProfile;
import me.mss1r.siegeworks.Siegeworks;
import me.mss1r.siegeworks.data.profile.BlockMaterialProfiles;
import me.mss1r.siegeworks.platform.MinecraftVersionCompat;
import me.mss1r.siegeworks.registry.SiegeworksSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public final class Ricochet {
    private Ricochet() {}

    public static final TagKey<EntityType<?>> ENABLED = TagKey.create(Registries.ENTITY_TYPE,
            MinecraftVersionCompat.id(Siegeworks.MOD_ID, "ricocheting"));
    private static final TagKey<Block> NO_BOUNCE = TagKey.create(Registries.BLOCK,
            MinecraftVersionCompat.id(Siegeworks.MOD_ID, "no_ricochet"));

    // Game tuning. Keep the surface audible even when a resource pack replaces its break sound.
    public enum Surface {
        STONE(.32, .76, .60, 1.12F, SoundEvents.POINTED_DRIPSTONE_STEP, 1.33F, .125F),
        WOOD(.23, .62, .43, 1.04F, SoundEvents.SHIELD_BLOCK, 1.31F, .032F),
        METAL(.38, .82, .67, 1.32F,
                //? if <1.21 {
                /*SoundEvents.NETHERITE_BLOCK_STEP,
                *///?} else {
                SoundEvents.HEAVY_CORE_STEP,
                //?}
                .95F, .278F),
        SOFT(.18, .56, .38, 1.10F, SoundEvents.DEEPSLATE_STEP, .75F, .013F);

        private final TagKey<Block> override;
        private final double grazing, slide, rebound;
        private final float pitch, bodyPitch, ring;
        private final SoundEvent body;

        Surface(double grazing, double slide, double rebound, float pitch, SoundEvent body, float bodyPitch, float ring) {
            override = TagKey.create(Registries.BLOCK, MinecraftVersionCompat.id(Siegeworks.MOD_ID,
                    "ricochet/" + name().toLowerCase(java.util.Locale.ROOT)));
            this.grazing = grazing;
            this.slide = slide;
            this.rebound = rebound;
            this.pitch = pitch;
            this.body = body;
            this.bodyPitch = bodyPitch;
            this.ring = ring;
        }

        public Vec3 bounce(Vec3 movement, Vec3 normal) {
            double inward = -movement.dot(normal);
            // Skip tiny hops instead of buzzing along a flat floor forever.
            if (inward * rebound < .045 || inward > movement.length() * grazing) return Vec3.ZERO;
            Vec3 result = movement.scale(slide).add(normal.scale(inward * (slide + rebound)));
            return result.lengthSqr() < .04 ? Vec3.ZERO : result;
        }

        public SoundType soundType() {
            return switch (this) {
                case METAL -> SoundType.METAL;
                case WOOD -> SoundType.WOOD;
                case STONE -> SoundType.STONE;
                case SOFT -> SoundType.GRAVEL;
            };
        }

        public void play(ServerLevel level, Vec3 point, SoundType soundType, double speed) {
            float volume = (float) Math.min(1, .32 + speed * .23);
            float variation = .96F + level.random.nextFloat() * .08F;
            sound(level, point, soundType.getBreakSound(), volume * .86F, pitch * variation);
            sound(level, point, body, volume * .63F, bodyPitch * variation);
            sound(level, point, SiegeworksSounds.RICOCHET.get(), volume * .245F, 1.36F * variation);
            if (ring * volume > .02F) sound(level, point, SoundEvents.ANVIL_LAND, volume * ring, 1.94F * variation);
        }
    }

    private static void sound(ServerLevel level, Vec3 p, SoundEvent event, float volume, float pitch) {
        level.playSound(null, p.x, p.y, p.z, event, SoundSource.BLOCKS, volume, pitch);
    }

    // At a tile seam vanilla can return the shared vertical face instead of the floor.
    // Only fix ties between full cubes. A step or an exposed corner really can stop the shot.
    public static BlockHitResult exposedFace(ServerLevel level, BlockState state, BlockHitResult hit, Vec3 motion) {
        BlockPos pos = hit.getBlockPos();
        Vec3 offset = hit.getLocation().subtract(Vec3.atCenterOf(pos));
        Direction candidate = null;
        for (Direction side : Direction.values()) {
            if (side.getAxis() == hit.getDirection().getAxis()) continue;
            var axis = side.getAxis();
            int sign = side.getAxisDirection().getStep();
            if (motion.get(axis) * sign >= 0 || Math.abs(offset.get(axis) * sign - .5) > 1E-7) continue;
            if (candidate != null) return hit;
            candidate = side;
        }
        if (candidate == null || !state.isCollisionShapeFullBlock(level, pos)) return hit;
        BlockPos neighbor = pos.relative(hit.getDirection());
        if (!level.getBlockState(neighbor).isCollisionShapeFullBlock(level, neighbor)) return hit;
        BlockPos outside = pos.relative(candidate);
        if (!level.getBlockState(outside).getCollisionShape(level, outside).isEmpty()) return hit;
        return hit.withDirection(candidate);
    }

    @Nullable
    public static Surface surface(ImpactMaterialProfile material) {
        return switch (material.ricochetSurface()) {
            case "metal" -> Surface.METAL;
            case "wood" -> Surface.WOOD;
            case "stone" -> Surface.STONE;
            case "soft" -> Surface.SOFT;
            default -> null;
        };
    }

    private static final Surface[] SURFACES = Surface.values();

    @Nullable
    public static Surface surface(ServerLevel level, BlockPos pos, BlockState state) {
        if (state.is(NO_BOUNCE) || !state.getFluidState().isEmpty()) return null;
        for (Surface surface : SURFACES) {
            if (state.is(surface.override)) return surface;
        }
        var material = BlockMaterialProfiles.forState(state).flatMap(profile -> profile.impactMaterial()).orElse(null);
        if (material != null) {
            Surface selected = surface(material);
            if (selected != null || !"auto".equals(material.ricochetSurface())) return selected;
        }
        if (state.getDestroySpeed(level, pos) <= .05F || BlockMaterialProfiles.resistance(state) <= 0) return null;
        SoundType sound = state.getSoundType();
        if (sound == SoundType.GLASS || sound == SoundType.WOOL || sound == SoundType.SNOW) return null;
        if (sound == SoundType.METAL || sound == SoundType.COPPER || sound == SoundType.NETHERITE_BLOCK
                || sound == SoundType.ANVIL) return Surface.METAL;
        if (sound == SoundType.WOOD || sound == SoundType.BAMBOO_WOOD || sound == SoundType.CHERRY_WOOD) return Surface.WOOD;
        if (sound == SoundType.GRAVEL || sound == SoundType.GRASS || sound == SoundType.SAND
                || sound == SoundType.MUD || sound == SoundType.ROOTED_DIRT) return Surface.SOFT;
        return Surface.STONE;
    }
}
