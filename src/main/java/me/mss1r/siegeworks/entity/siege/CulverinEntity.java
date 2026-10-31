package me.mss1r.siegeworks.entity.siege;

import me.mss1r.axiomata.loading.LoadingRequirement;
import me.mss1r.siegeworks.item.ArtilleryPowderCosts;
import me.mss1r.axiomata.collision.CollisionShape;
import me.mss1r.siegeworks.gameplay.collision.generated.GeneratedCollisionShapes;
import me.mss1r.siegeworks.gameplay.audio.SiegeSoundProfile;
import me.mss1r.siegeworks.particle.SiegeParticleEffects;
import me.mss1r.siegeworks.registry.SiegeworksSounds;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class CulverinEntity extends AbstractFieldGunEntity {
    @Override
    public me.mss1r.siegeworks.gameplay.towing.TowingProfile towingProfile() {
        Vec3 pivot = new Vec3(0, 10.0 / 16, 1.0 / 16);
        Vec3 left = new Vec3(2.0 / 16, 1.5 / 16, 42.0 / 16).subtract(pivot)
                .xRot((float)Math.toRadians(GEOMETRY.carriageElevationDegrees())).add(pivot);
        return super.towingProfile().withArticulation(new me.mss1r.siegeworks.gameplay.towing.TowingProfile.ShaftGeometry(
                left, new Vec3(-left.x, left.y, left.z)));
    }
    private static final Vec3 DRAFT_MOUNT_OFFSET = new Vec3(0.0D, 0.0D, -5.375D);
    private static final LoadingRequirement[] LOAD_STAGES = createLoadStages(ArtilleryPowderCosts.CULVERIN);
    private static final FieldGunGeometry GEOMETRY = new FieldGunGeometry(
            13.7D / 16.0D, -0.3D / 16.0D, 4.5D / 16.0D, 22.3D / 16.0D,
            9.0D / 16.0D, -7.7D / 16.0D,
            12.5F, 20.0F);
    private static final SiegeSoundProfile SOUND_PROFILE = SiegeSoundProfile.defaults()
            .withMovementSound(SiegeworksSounds.SIEGE_ENGINE_MOVE.get())
            .withFiringSound(SiegeworksSounds.CANNON_FIRE.get())
            .withFiringRange(256.0D)
            .withFiringVolume(1.9F);

    public CulverinEntity(EntityType<? extends LivingEntity> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return LivingEntity.createLivingAttributes()
                .add(Attributes.MAX_HEALTH, 70.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.065D)
                .add(Attributes.KNOCKBACK_RESISTANCE, 240.0D);
    }

    @Override
    protected LoadingRequirement[] getLoadStages() {
        return LOAD_STAGES;
    }

    @Override
    protected FieldGunGeometry getFieldGunGeometry() {
        return GEOMETRY;
    }

    @Override
    protected SiegeParticleEffects.MuzzleProfile getMuzzleProfile() {
        return SiegeParticleEffects.MuzzleProfile.CULVERIN;
    }

    @Override
    protected CollisionShape getBodyCollisionShape() {
        return GeneratedCollisionShapes.CULVERIN_BODY;
    }

    @Override
    protected CollisionShape getCannonCollisionShape() {
        return GeneratedCollisionShapes.CULVERIN_CANNON;
    }

    @Override
    protected boolean supportsDraftMounts() {
        return true;
    }

    @Override
    protected Vec3 getDraftMountOffset() {
        return DRAFT_MOUNT_OFFSET;
    }

    @Override
    public SiegeSoundProfile getSoundProfile() {
        return SOUND_PROFILE;
    }
}
