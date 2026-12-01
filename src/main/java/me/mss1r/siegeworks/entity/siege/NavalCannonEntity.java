package me.mss1r.siegeworks.entity.siege;

import java.util.List;
import me.mss1r.axiomata.collision.CollisionGroup;
import me.mss1r.axiomata.collision.CollisionShape;
import me.mss1r.axiomata.collision.StructureCollisionResolver;
import me.mss1r.axiomata.collision.StructureGeometry;
import me.mss1r.axiomata.collision.StructureTransform;
import me.mss1r.axiomata.loading.LoadingRequirement;
import me.mss1r.axiomata.collision.system.StructureCollisionSystem;
import me.mss1r.siegeworks.entity.projectile.CannonProjectile;
import me.mss1r.siegeworks.gameplay.audio.SiegeSoundProfile;
import me.mss1r.siegeworks.gameplay.collision.generated.GeneratedNavalCannonShapes;
import me.mss1r.siegeworks.item.ArtilleryPowderCosts;
import me.mss1r.siegeworks.particle.SiegeParticleEffects;
import me.mss1r.siegeworks.registry.SiegeworksEntities;
import me.mss1r.siegeworks.registry.SiegeworksSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class NavalCannonEntity extends AbstractFieldGunEntity {
    public static final int CALIBER_MM = 150;
    private static final LoadingRequirement[] LOAD_STAGES = createLoadStages(ArtilleryPowderCosts.NAVAL_CANNON);
    private static final FieldGunGeometry GEOMETRY = new FieldGunGeometry(
            13.3D / 16.0D, 9.2D / 16.0D, 1.4D / 16.0D, 23.925D / 16.0D,
            7.0D / 16.0D, -17.0D / 16.0D, NavalCannonElevation.MAXIMUM, -NavalCannonElevation.MINIMUM);
    private static final SiegeSoundProfile SOUND_PROFILE = SiegeSoundProfile.defaults()
            .withMovementSound(SiegeworksSounds.SIEGE_ENGINE_MOVE.get())
            .withFiringSound(SiegeworksSounds.CANNON_FIRE.get())
            .withFiringRange(256.0D)
            .withFiringVolume(1.9F);

    public NavalCannonEntity(EntityType<? extends LivingEntity> type, Level level) {
        super(type, level);
        setTrackedPitch(-NavalCannonElevation.NEUTRAL);
        setXRot(getTrackedPitch());
        xRotO = getXRot();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return LivingEntity.createLivingAttributes()
                .add(Attributes.MAX_HEALTH, 85.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.045D)
                .add(Attributes.KNOCKBACK_RESISTANCE, 240.0D);
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (getVehicle() instanceof CargoWagonEntity) return InteractionResult.PASS;
        if (level() instanceof ServerLevel && hand == InteractionHand.MAIN_HAND && player.getMainHandItem().is(Items.LEAD)) {
            return CargoWagonEntity.selectCargo(this, player, player.getMainHandItem());
        }
        return super.interact(player, hand);
    }

    @Override
    public boolean canPivotInPlace(Entity operator) {
        return false;
    }

    @Override
    public boolean canOperate(LivingEntity operator) {
        return !(getVehicle() instanceof CargoWagonEntity) && super.canOperate(operator);
    }

    @Override
    public void tick() {
        if (getVehicle() instanceof CargoWagonEntity) {
            if (level().isClientSide) resetClientInterpolation();
            setDeltaMovement(Vec3.ZERO);
            StructureCollisionSystem.unregister(this);
            return;
        }
        super.tick();
    }

    public float renderedCargoPitch(float partialTick) {
        return getVehicle() instanceof CargoWagonEntity wagon ? wagon.cargoPose(partialTick).pitch() : 0.0F;
    }

    @Override
    public List<CollisionGroup> collisionGroups() {
        return getVehicle() instanceof CargoWagonEntity ? List.of() : super.collisionGroups();
    }

    @Override
    public List<CollisionGroup> previousCollisionGroups() {
        return getVehicle() instanceof CargoWagonEntity ? List.of() : super.previousCollisionGroups();
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        return getVehicle() instanceof CargoWagonEntity ? getBoundingBox().inflate(2) : super.getBoundingBoxForCulling();
    }

    @Override
    public boolean canBeCollidedWith() {
        return !(getVehicle() instanceof CargoWagonEntity) && super.canBeCollidedWith();
    }

    public boolean readyForWagon() {
        return isFullyBuilt() && !isPassenger() && !isVehicle() && !isDismantling()
                && getCooldown() == 0 && !hasLoadingAction();
    }

    boolean releaseOnGround(ServerLevel level, Vec3 ground, float yaw) {
        // Probe the actual support surface around the ramp toe. The tilted render pose
        // can put the entity origin below that surface even when both axles look correct.
        AABB feet = getBoundingBox().move(ground.subtract(position()));
        AABB probe = new AABB(feet.minX, ground.y - 0.10D, feet.minZ,
                feet.maxX, ground.y + 0.02D, feet.maxZ);
        double top = Double.NEGATIVE_INFINITY;
        for (var shape : level.getBlockCollisions(this, probe)) {
            for (AABB part : shape.toAabbs()) {
                if (part.intersects(probe) && part.maxY <= probe.maxY) top = Math.max(top, part.maxY);
            }
        }
        if (!Double.isFinite(top)) return false;
        var frame = new StructureTransform(ground.x, top, ground.z, yaw);
        var groups = super.collisionGroups();
        AABB body = feet.move(0, top - ground.y, 0);
        AABB bounds = body.minmax(StructureCollisionResolver.worldBounds(frame, groups));
        BlockPos min = BlockPos.containing(bounds.minX, bounds.minY, bounds.minZ);
        BlockPos max = BlockPos.containing(Math.nextDown(bounds.maxX), bounds.maxY, Math.nextDown(bounds.maxZ));
        if (!level.getWorldBorder().isWithinBounds(min) || !level.getWorldBorder().isWithinBounds(max)
                || !level.hasChunksAt(min, max)) return false;
        for (var shape : level.getBlockCollisions(this, bounds)) {
            for (AABB part : shape.toAabbs()) {
                if (body.intersects(part) || StructureCollisionResolver.intersects(frame, groups, part, 0)) return false;
            }
        }
        for (var other : StructureCollisionSystem.structuresNear(this, bounds)) {
            if (other != getVehicle() && StructureCollisionResolver.resolveStructures(
                    other.collisionTransform(), StructureGeometry.solid(other), frame, groups, Vec3.ZERO)
                    .pushOut().lengthSqr() > 1.0E-10D) return false;
        }
        stopRiding();
        setPos(ground.x, top, ground.z);
        applyYaw(yaw);
        setDeltaMovement(Vec3.ZERO);
        resetFallDistance();
        setOnGround(true);
        StructureCollisionSystem.register(this);
        return true;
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
    public int getRoundShotCaliber() {
        return CALIBER_MM;
    }

    @Override
    protected boolean supportsStoneRoundShot() {
        return false;
    }

    @Override
    protected boolean supportsScattershot() {
        return false;
    }

    @Override
    protected EntityType<CannonProjectile> ironRoundShotType() {
        return SiegeworksEntities.NAVAL_CANNON_BALL.get();
    }

    @Override
    protected SiegeParticleEffects.MuzzleProfile getMuzzleProfile() {
        return SiegeParticleEffects.MuzzleProfile.CULVERIN;
    }

    @Override
    protected CollisionShape getBodyCollisionShape() {
        return GeneratedNavalCannonShapes.BODY;
    }

    @Override
    protected CollisionShape getCannonCollisionShape() {
        return GeneratedNavalCannonShapes.BARREL;
    }

    @Override
    protected float barrelCollisionPitch(float aimPitch) {
        return aimPitch - NavalCannonElevation.NEUTRAL;
    }

    @Override
    public SiegeSoundProfile getSoundProfile() {
        return SOUND_PROFILE;
    }

    @Override
    protected float rollReportPitch() {
        return 0.88F + random.nextFloat() * 0.04F;
    }

    @Override
    protected float reportLowLayerVolume() {
        return 3.45F;
    }

    @Override
    protected Vec3 getOperatorOffset(Entity entity) {
        return new Vec3(0.0D, 0.0D, 26.75D / 16.0D);
    }

    @Override
    protected float operatorViewOffsetDegrees() {
        return 0.0F;
    }
}
