package me.mss1r.siegeworks.entity.base;

import me.mss1r.siegeworks.api.SiegeEvents;
import me.mss1r.siegeworks.api.SiegeEngineControl;
import me.mss1r.siegeworks.api.SiegeAmmunitionMode;
import me.mss1r.axiomata.ballistics.Ballistics;
import me.mss1r.siegeworks.api.SiegeOperationState;
import me.mss1r.axiomata.blueprint.api.BlueprintTags;
import me.mss1r.siegeworks.config.SiegeworksServerConfig;
import me.mss1r.siegeworks.debug.SiegeworksDebug;
import me.mss1r.siegeworks.gameplay.collision.SiegeTerrainCollision;
import me.mss1r.siegeworks.gameplay.upgrade.EngineFinishController;
import me.mss1r.siegeworks.gameplay.crew.SiegePassengerPhysics;
import me.mss1r.siegeworks.gameplay.movement.SiegeMovementPhysics;
import me.mss1r.siegeworks.gameplay.movement.SiegeTransformInterpolator;
import me.mss1r.siegeworks.gameplay.movement.SiegeDriveState;
import me.mss1r.axiomata.collision.CollidableStructure;
import me.mss1r.axiomata.collision.CollisionGroup;
import me.mss1r.axiomata.collision.CollisionPart;
import me.mss1r.axiomata.collision.CollisionShape;
import me.mss1r.axiomata.collision.system.StructureCollisionSystem;
import me.mss1r.axiomata.collision.system.StructureTerrainCollision;
import me.mss1r.axiomata.collision.StructureTransform;
import me.mss1r.siegeworks.gameplay.audio.SiegeSoundPlayer;
import me.mss1r.siegeworks.gameplay.audio.SiegeSoundProfile;
import me.mss1r.siegeworks.item.SiegeDeploymentItemLookup;
import me.mss1r.siegeworks.gameplay.deployment.SiegeDeploymentLimits;
import me.mss1r.siegeworks.gameplay.deployment.SiegeDeploymentState;
import me.mss1r.siegeworks.gameplay.damage.SiegeAttackPolicy;
import me.mss1r.siegeworks.gameplay.ownership.SiegeAccess;
import me.mss1r.siegeworks.gameplay.ownership.SiegeCaptureController;
import me.mss1r.siegeworks.gameplay.ownership.SiegeOwnerActivity;
import me.mss1r.siegeworks.gameplay.ownership.SiegeOwnership;
import me.mss1r.axiomata.ballistics.profile.ProjectilePhysicsProfile;
import me.mss1r.siegeworks.data.profile.ScattershotProfile;
import me.mss1r.siegeworks.data.profile.SiegeProfileCatalogs;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import me.mss1r.axiomata.blueprint.api.construction.BuildProgress;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageTypes;
import me.mss1r.axiomata.blueprint.api.construction.UnderConstruction;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import me.mss1r.siegeworks.gameplay.towing.DraftVehicle;
import me.mss1r.siegeworks.gameplay.towing.TowingProfile;
import me.mss1r.siegeworks.gameplay.towing.DraftTeam;
import org.jetbrains.annotations.Nullable;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;

import java.util.*;

public abstract class AbstractSiegeEntity extends LivingEntity
        implements SiegeEngineControl, DraftVehicle, CollidableStructure, UnderConstruction,
        me.mss1r.axiomata.ballistics.StructuralImpactTarget {
    protected static final EntityDataAccessor<Float> TRACKED_YAW =
            SynchedEntityData.defineId(AbstractSiegeEntity.class, EntityDataSerializers.FLOAT);
    protected static final EntityDataAccessor<Float> TRACKED_PITCH =
            SynchedEntityData.defineId(AbstractSiegeEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> DRIVE_SPEED =
            SynchedEntityData.defineId(AbstractSiegeEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> STEERING_SPEED =
            SynchedEntityData.defineId(AbstractSiegeEntity.class, EntityDataSerializers.FLOAT);
    static final EntityDataAccessor<Integer> COOLDOWN =
            SynchedEntityData.defineId(AbstractSiegeEntity.class, EntityDataSerializers.INT);
    static final EntityDataAccessor<Integer> LOAD_STAGE =
            SynchedEntityData.defineId(AbstractSiegeEntity.class, EntityDataSerializers.INT);
    static final EntityDataAccessor<String> AMMO_LOADED =
            SynchedEntityData.defineId(AbstractSiegeEntity.class, EntityDataSerializers.STRING);
    static final EntityDataAccessor<Integer> SCATTERSHOT_COUNT =
            SynchedEntityData.defineId(AbstractSiegeEntity.class, EntityDataSerializers.INT);
    static final EntityDataAccessor<String> AUTOMATED_AMMUNITION_MODE =
            SynchedEntityData.defineId(AbstractSiegeEntity.class, EntityDataSerializers.STRING);
    static final EntityDataAccessor<Integer> WINDING_TIME =
            SynchedEntityData.defineId(AbstractSiegeEntity.class, EntityDataSerializers.INT);
    static final EntityDataAccessor<Integer> WINDING_TOTAL =
            SynchedEntityData.defineId(AbstractSiegeEntity.class, EntityDataSerializers.INT);
    static final EntityDataAccessor<Float> SHOT_POWER =
            SynchedEntityData.defineId(AbstractSiegeEntity.class, EntityDataSerializers.FLOAT);
    protected static final EntityDataAccessor<Boolean> IS_PICKED =
            SynchedEntityData.defineId(AbstractSiegeEntity.class, EntityDataSerializers.BOOLEAN);
    static final EntityDataAccessor<Boolean> ATTACK_HAPPENED =
            SynchedEntityData.defineId(AbstractSiegeEntity.class, EntityDataSerializers.BOOLEAN);
    protected static final EntityDataAccessor<Boolean> DISMANTLING =
            SynchedEntityData.defineId(AbstractSiegeEntity.class, EntityDataSerializers.BOOLEAN);
    protected static final EntityDataAccessor<Integer> DISMANTLE_PROGRESS =
            SynchedEntityData.defineId(AbstractSiegeEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Byte> FINISH =
            SynchedEntityData.defineId(AbstractSiegeEntity.class, EntityDataSerializers.BYTE);

    public float lastRiderYaw;
    public float lastRiderPitch;
    public float wheelRotation;
    private final SiegeOwnership ownership = new SiegeOwnership();
    private boolean tickingOnClient;
    private final SiegeCaptureController capture = new SiegeCaptureController(this);
    private final SiegeDeploymentState deployment = new SiegeDeploymentState(this);
    protected final SiegeSoundPlayer audio = new SiegeSoundPlayer(this);
    private final SiegeTransformInterpolator interpolation = new SiegeTransformInterpolator(this);
    private final SiegeAim aiming = new SiegeAim(this);
    private final SiegeWeaponState weapon = new SiegeWeaponState(getEntityData());
    private final SiegeMaintenance maintenance = new SiegeMaintenance(this);
    private final EngineFinishController finish = new EngineFinishController(this, FINISH);
    protected final SiegeLoading loading = new SiegeLoading(this);
    private final BuildProgress construction = BuildProgress.finished();
    private final SiegeDurability durability = new SiegeDurability(this);
    private final DraftTeam towing = new DraftTeam(this);
    private final SiegeCrew crew = new SiegeCrew(this);
    private final SiegeDriveState drive = new SiegeDriveState();

    public AbstractSiegeEntity(EntityType<? extends LivingEntity> type, Level level) {
        super(type, level);
        setNoGravity(false);
    }

    @Override
    //? if <1.21 {
    /*protected void defineSynchedData() {
        super.defineSynchedData();
        SynchedEntityData data = this.entityData;
    *///?} else {
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        var data = builder;
    //?}
        data.define(TRACKED_YAW, 0.0f);
        data.define(TRACKED_PITCH, 0.0f);
        data.define(DRIVE_SPEED, 0.0f);
        data.define(STEERING_SPEED, 0.0f);
        data.define(COOLDOWN, 0);
        data.define(LOAD_STAGE, 0);
        data.define(AMMO_LOADED, "");
        data.define(SCATTERSHOT_COUNT, 0);
        data.define(AUTOMATED_AMMUNITION_MODE, SiegeAmmunitionMode.AUTO.serializedName());
        data.define(WINDING_TIME, 0);
        data.define(WINDING_TOTAL, 0);
        data.define(SHOT_POWER, 1.0f);
        data.define(IS_PICKED, false);
        data.define(ATTACK_HAPPENED, true);
        data.define(DISMANTLING, false);
        data.define(DISMANTLE_PROGRESS, 0);
        data.define(FINISH, (byte) 0);
    }

    public static final float STEP_HEIGHT = 1.25F;

    @Override
    public float maxUpStep() {
        return STEP_HEIGHT;
    }

    private static final int UNSTICK_INTERVAL_TICKS = 10;
    private static final int ABANDONMENT_CHECK_INTERVAL_TICKS = 1200;

    public float geometryStepHeight() {
        return maxUpStep();
    }

    public boolean usesGeometryTerrainCollision() {
        return SiegeworksServerConfig.isGeometryTerrainCollisionEnabled()
                && !solidCollisionGroups().isEmpty();
    }

    public boolean isTerrainCollisionExcluded(CollisionGroup group) {
        return false;
    }

    @Override
    public void move(MoverType type, Vec3 movement) {
        if (movement.y < 0 && !noPhysics && !isPassenger() && !level().isClientSide) {
            movement = recoverFooting(movement);
        }
        // Pistons and other external movers bypass the normal drive/step calculation.
        if (type != MoverType.SELF && !noPhysics && !isPassenger() && usesGeometryTerrainCollision()) {
            movement = StructureTerrainCollision.clampMotion(this, movement);
        }
        super.move(type, movement);
    }

    private Vec3 recoverFooting(Vec3 movement) {
        double top = SiegeTerrainCollision.embeddedFloorTop(this);
        double rise = top - getBoundingBox().minY;
        if (rise <= 0) return movement;

        // Vanilla clips an approach to a surface, but gravity can carry a box already
        // inside a block straight through it. Recover vertically only with headroom.
        Vec3 lift = new Vec3(0, rise, 0);
        if (!usesGeometryTerrainCollision() || StructureTerrainCollision.clampMotion(this, lift).distanceToSqr(lift) < 1.0E-16D) {
            super.move(MoverType.SELF, lift);
        }
        resetFallDistance();
        if (getBoundingBox().minY >= top) return movement;

        // Pinned under a ceiling: allow a sideways exit without sinking deeper.
        setDeltaMovement(getDeltaMovement().multiply(1, 0, 1));
        return movement.multiply(1, 0, 1);
    }

    // We already checked the model against walls. Vanilla still needs the wheel box for steps.
    @Override
    public boolean movesByGeometry() {
        return false;
    }

    public void setTrackedYaw(float yaw) {
        aiming.setTrackedYaw(yaw);
    }

    public float getTrackedYaw() {
        return aiming.trackedYaw();
    }

    public void setPassengerAimTargetYaw(float yaw) {
        aiming.setPassengerTargetYaw(yaw);
    }

    public void setPassengerAimTargetPitch(float pitch) {
        aiming.setPassengerTargetPitch(pitch);
    }

    public void turnTowardsYaw(float targetYaw) {
        aiming.turnTowardsYaw(targetYaw);
    }

    public void applyYaw(float yaw) {
        aiming.applyYaw(yaw);
    }

    public static boolean isDraftMount(Entity entity) {
        return DraftTeam.isDraftMount(entity);
    }

    public AbstractHorse getTowingMount() {
        return towing.primaryMount();
    }

    public List<AbstractHorse> getTowingMounts() {
        return towing.mounts();
    }

    @Override
    public int getTowingMountSlot(Entity entity) {
        return towing.mountSlot(entity);
    }

    public boolean isTowed() {
        return towing.towed();
    }

    protected static final float TOWED_YAW_TURN_MULTIPLIER = 1.5f;

    @Nullable
    public TowingProfile towingProfile() {
        return null;
    }

    public boolean allowsDraftMountAlongside(Entity passenger) {
        return false;
    }

    public boolean isTowable() {
        return towing.towable();
    }

    public float towedModelTurnDegrees() {
        return towing.modelTurnDegrees();
    }

    public Vec3 getTowPivotOffset() {
        return towing.defaultPivotOffset();
    }

    public Vec3 towPivotWorldOffset() {
        return towing.pivotWorldOffset();
    }

    protected float getYawTurnSpeedDegrees() {
        return isTowed() ? 1.0f * TOWED_YAW_TURN_MULTIPLIER : 1.0f;
    }

    protected boolean usesIndependentAimYaw() {
        return false;
    }

    public final boolean usesIndependentAim() {
        return usesIndependentAimYaw();
    }

    protected boolean usesIndependentAimPitch() {
        return false;
    }

    public final boolean usesIndependentPitchAim() {
        return usesIndependentAimPitch();
    }

    protected float getPitchTurnSpeedDegrees() {
        return 1.0F;
    }

    protected float resolveAimPitch(float current, float requested) {
        return Mth.clamp(requested, getMinAimPitch(), getMaxAimPitch());
    }

    protected boolean animatesUnoccupiedPitchOnClient() {
        return false;
    }

    public void applyClientAimInput(float yawDelta, float pitchDelta) {
        aiming.applyClientPitchInput(pitchDelta);
    }

    public final float getClientAimTargetPitch() {
        return aiming.clientPitchTarget();
    }

    public final float getClientPredictedAimPitch() {
        return aiming.clientPitch();
    }

    protected final void setClientPredictedAimPitch(float pitch) {
        aiming.setClientPitch(pitch);
    }

    public boolean shouldPredictYawOnClient() {
        return false;
    }

    public void setTrackedPitch(float pitch) {
        aiming.setTrackedPitch(pitch);
    }

    public float getMinAimPitch() {
        return -20.0F;
    }

    public float getMaxAimPitch() {
        return 10.0F;
    }

    public float getTrackedPitch() {
        return aiming.trackedPitch();
    }

    public void turnTowardsPitch(float targetPitch) {
        aiming.turnTowardsPitch(targetPitch);
    }

    protected float getAimingRenderYaw() {
        return usesIndependentAimYaw() ? getTrackedYaw() : getVisualRotationYInDegrees();
    }

    protected float getAimingRenderPitch() {
        return level().isClientSide && usesIndependentAimPitch() ? aiming.clientPitch() : getTrackedPitch();
    }

    public void updateRenderedAim(float partialTick) {
        aiming.updateRendered(partialTick);
    }

    public float getRenderedAimYaw() {
        return aiming.renderedYaw();
    }

    public float getRenderedAimPitch() {
        return aiming.renderedPitch();
    }

    public void setCooldown(int cooldown) {
        weapon.setCooldown(cooldown);
    }

    final int cooldownTotalTicks() {
        return weapon.cooldownTotalTicks();
    }

    public int getCooldown() {
        return weapon.cooldown();
    }

    protected void startRecovery() {
        setCooldown(SiegeworksServerConfig.getRecoveryTicks(getType()));
    }

    protected final boolean allowFire(LivingEntity operator) {
        if (!isOperational()) return false;
        var request = new SiegeEvents.Request(new SiegeEvents.Action(this, operator, getOwnerUuid(), null));
        SiegeEvents.FIRE_CHECK.invoker().check(request);
        return request.allowed();
    }

    protected final void notifyFired(LivingEntity operator) {
        SiegeEvents.FIRED.invoker().accept(new SiegeEvents.Action(this, operator, getOwnerUuid(), null));
    }

    public final boolean requestDebugInstantFire(Player player) {
        if (!SiegeworksDebug.instantFire()
                || !player.isCreative()
                || !player.hasPermissions(2)
                || !(level() instanceof ServerLevel serverLevel)) {
            return false;
        }

        if (!allowFire(player) || !debugInstantFire(serverLevel, player)) {
            return false;
        }

        loading.clear();
        setWindingTime(0);
        notifyFired(player);
        return true;
    }

    protected boolean debugInstantFire(ServerLevel serverLevel, Player operator) {
        return false;
    }

    private boolean requestDebugAutoDrive(Player player) {
        if (!SiegeworksDebug.autoDrive() || !isOperational()
                || !player.isCreative()
                || !player.hasPermissions(2)
                || !(level() instanceof ServerLevel)) {
            return false;
        }

        boolean debugAutoDriving = drive.toggleDebugAutoDriving();
        player.displayClientMessage(Component.literal(
                "Debug auto-drive: " + (debugAutoDriving ? "on" : "off")), true);
        return true;
    }

    protected int getCooldownElapsedTicks() {
        return weapon.cooldownElapsedTicks();
    }

    public void setLoadStage(int stage) {
        weapon.setLoadStage(stage);
        loading.cancelIfStageChanged(weapon.loadStage());
    }

    public int getLoadStage() {
        return weapon.loadStage();
    }

    public void setAmmoLoaded(String ammo) {
        weapon.setAmmunition(ammo);
    }

    public String getAmmoLoaded() {
        return weapon.ammunition();
    }

    public boolean hasAmmoLoaded() {
        return weapon.hasAmmunition();
    }

    public int getScattershotCount() {
        return weapon.scattershotCount();
    }

    public void setScattershotCount(int count) {
        weapon.setScattershotCount(count);
    }

    public SiegeAmmunitionMode getAutomatedAmmunitionMode() {
        return weapon.automatedAmmunitionMode();
    }

    public void setAutomatedAmmunitionMode(SiegeAmmunitionMode mode) {
        weapon.setAutomatedAmmunitionMode(mode);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        durability.save(tag);
        aiming.save(tag);
        weapon.save(tag);
        crew.save(tag);
        ownership.save(tag);
        deployment.save(tag);
        maintenance.save(tag);
        finish.save(tag);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        durability.load(tag);

        // Older saves stored progress here. Axiomata reads its own copy afterwards if present.
        if (tag.contains("Construction")) {
            construction.load(tag.getCompound("Construction"));
        }
        aiming.load(tag);
        weapon.load(tag);
        crew.load(tag);
        deployment.load(tag);
        if (!ownership.load(tag)) {
            ownership.set(legacyOwner());
        }
        maintenance.load(tag);
        finish.load(tag);
        loading.clear();
    }

    public void setDeploymentIdentity(UUID ownerUuid, String groupKey) {
        deployment.setIdentity(ownerUuid, groupKey);
        ownership.claim(ownerUuid);
    }

    public UUID getDeploymentOwnerUuid() {
        return deployment.ownerUuid();
    }

    public String getDeploymentGroup() {
        return deployment.groupKey();
    }

    public void setWindingTime(int time) {
        weapon.setWindingTime(time);
    }

    public int getWindingTime() {
        return weapon.windingTime();
    }

    protected void setWindingTotal(int ticks) {
        weapon.setWindingTotal(ticks);
    }

    public int getWindingTotal() {
        return weapon.windingTotal();
    }

    public boolean isWindingComplete() {
        return weapon.windingComplete();
    }

    public void setShotPower(float power) {
        weapon.setShotPower(power);
    }

    public float getShotPower() {
        return weapon.shotPower();
    }

    public float getMinShotPower() {
        return SiegeWeaponState.MINIMUM_SHOT_POWER;
    }

    public float getMaxShotPower() {
        return SiegeWeaponState.MAXIMUM_SHOT_POWER;
    }

    protected InteractionResult cycleShotPower(Player player) {
        weapon.cycleShotPower();
        player.displayClientMessage(Component.translatable("siege.tension.set", weapon.shotPowerBar()), true);
        return InteractionResult.SUCCESS;
    }

    public void setPicked(boolean picked) {
        this.entityData.set(IS_PICKED, picked);
    }

    public boolean isPicked() {
        return this.entityData.get(IS_PICKED);
    }

    public void setAttackHappened(boolean happened) {
        weapon.setAttackHappened(happened);
    }

    public boolean hasAttackHappened() {
        return weapon.attackHappened();
    }

    public EngineFinishController finish() {
        return finish;
    }

    public String finishTextureSuffix() {
        return EngineFinishController.textureSuffix(entityData.get(FINISH));
    }

    public final boolean isOperational() {
        return isAlive() && isFullyBuilt() && !isDismantling() && !isBeingCaptured();
    }

    public boolean isDismantling() {
        return this.entityData.get(DISMANTLING);
    }

    public int getDismantleProgress() {
        return this.entityData.get(DISMANTLE_PROGRESS);
    }

    /** Used for damage credit. The operator can change without transferring ownership. */
    @Nullable
    public Entity getOperator() {
        return crew.lastOperator();
    }

    public void setOperator(@Nullable Entity operator) {
        crew.remember(operator);
        if (operator != null && level() instanceof ServerLevel serverLevel) {
            UUID claimant = SiegeOwnership.claimantOf(operator);
            if (ownership.claim(claimant) && getDeploymentOwnerUuid() == null) {
                SiegeDeploymentLimits.Deployment claimed = SiegeDeploymentLimits.forOwner(serverLevel, claimant);
                deployment.setIdentity(claimed.ownerUuid(), claimed.groupKey());
            }
        }
    }

    @Nullable
    public UUID getOwnerUuid() {
        return ownership.ownerUuid();
    }

    public void setOwnerUuid(@Nullable UUID ownerUuid) {
        ownership.set(ownerUuid);
    }

    public boolean claimOwnership(@Nullable UUID claimant) {
        return ownership.claim(claimant);
    }

    public boolean isOwnedBy(@Nullable UUID playerUuid) {
        return ownership.isOwnedBy(playerUuid);
    }

    public boolean releaseIfAbandoned(ServerLevel level, long nowMillis) {
        UUID owner = getOwnerUuid();
        int days = SiegeworksServerConfig.getAbandonAfterDays();
        if (owner == null || days <= 0 || capture.isActive() || SiegeOwnerActivity.sideSeenWithin(
                level, owner, java.util.concurrent.TimeUnit.DAYS.toMillis(days), nowMillis)) {
            return false;
        }
        ownership.set(null);
        SiegeDeploymentLimits.unregister(this);
        deployment.setIdentity(null, "");
        return true;
    }

    public boolean isBeingCaptured() {
        return capture.isActive();
    }

    @Nullable
    public SiegeCaptureController.Refusal captureRefusal(Entity entity) {
        return capture.refusal(entity);
    }

    public boolean isCapturable() {
        return true;
    }

    protected InteractionResult boardForCapture(Player player) {
        if (!canAddPassenger(player) || !player.startRiding(this)) {
            return InteractionResult.FAIL;
        }
        setOperator(player);
        return InteractionResult.SUCCESS;
    }

    protected InteractionResult captureStanding(Player player) {
        return capture.beginStanding(player) ? InteractionResult.SUCCESS : InteractionResult.FAIL;
    }

    @Nullable
    private UUID legacyOwner() {
        if (getDeploymentOwnerUuid() != null) {
            return getDeploymentOwnerUuid();
        }
        UUID lastOperator = crew.lastOperatorUuid();
        return SiegeOwnership.isKnownPlayer(level().getServer(), lastOperator) ? lastOperator : null;
    }

    public float getWheelRotation() {
        return wheelRotation;
    }

    public float getLeftWheelRotation() {
        return drive.leftWheelRotation(wheelRotation);
    }

    public float getRightWheelRotation() {
        return drive.rightWheelRotation(wheelRotation);
    }

    public boolean hasDifferentialDrive() {
        return false;
    }

    private boolean clientRotationIsAimed() {
        return !usesIndependentAimYaw();
    }

    public boolean canPivotInPlace(Entity operator) {
        return hasDifferentialDrive() && operator != null && !isDraftMount(operator);
    }

    public double getVisualHorizontalTravelSpeed() {
        return drive.visualHorizontalTravelSpeed();
    }

    public abstract SiegeSoundProfile getSoundProfile();

    protected float getPassengerOffsetYaw(Entity entity) {
        return getVisualRotationYInDegrees();
    }

    public final float getPassengerSeatYaw(Entity entity) {
        return getPassengerOffsetYaw(entity);
    }

    public final float getPassengerVisualYaw(Entity entity) {
        float heading = getPassengerOffsetYaw(entity);
        return heading + (isDraftMount(entity) ? draftMountYawOffset() : operatorViewOffsetDegrees());
    }

    protected float draftMountYawOffset() {
        return 0.0F;
    }

    public float previousDraftMountYaw() {
        return yBodyRotO;
    }

    protected boolean usesReinSteering() {
        return false;
    }

    protected float operatorViewOffsetDegrees() {
        return 0.0F;
    }

    public final Vec3 getPassengerOffset(Entity entity) {
        Vec3 mountOffset = towing.mountOffset(entity);
        return mountOffset == null ? getOperatorOffset(entity) : steeredDraftOffset(mountOffset);
    }

    protected Vec3 steeredDraftOffset(Vec3 mountOffset) {
        return mountOffset;
    }

    protected Vec3 getOperatorOffset(Entity entity) {
        return Vec3.ZERO;
    }

    public abstract Vec3 getPlayerPOV();

    public Vec3 boardingSpot(LivingEntity passenger) {
        return position();
    }

    public final boolean canAddPassenger(Entity entity) {
        if (!isFullyBuilt() || isDismantling()) return false;
        if (isDraftMount(entity)) {
            return towing.canAddDraftMount(entity);
        }
        if (!SiegeAccess.allows(entity, this, SiegeAccess.Action.USE) && capture.refusal(entity) != null) {
            return false;
        }
        if (towing.towed() && !takesPassengersWhileTowed(entity)) {
            return false;
        }
        return canAddOperator(entity);
    }

    protected boolean takesPassengersWhileTowed(Entity entity) {
        return false;
    }

    public int crewCapacity() {
        return 1;
    }

    protected boolean canAddOperator(Entity entity) {
        return getPassengers().isEmpty() && isSupportedDirectOperator(entity);
    }

    @Override
    public BuildProgress buildProgress() {
        return construction;
    }

    @Override
    public void orientForPlacement(float yaw) {
        setTrackedYaw(yaw);
        holdConstructionHeading();
    }

    protected boolean isPlayerControlledDraftMount(Entity passenger) {
        return towing.isPlayerControlledDraftMount(passenger);
    }

    public final boolean shouldPassengerControlRotation(Entity passenger) {
        return towing.isDrivenDraftMount(passenger)
                || !capture.isCapturer(passenger) && operatorControlsRotation(passenger);
    }

    public final boolean shouldPassengerControlMovement(Entity passenger) {
        return towing.isDrivenDraftMount(passenger)
                || !capture.isCapturer(passenger) && operatorControlsMovement(passenger);
    }

    public LivingEntity getReinsHolder() {
        return towing.reinsHolder();
    }

    public final boolean shouldPassengerBodyFollowSiege(Entity passenger) {
        return isPlayerControlledDraftMount(passenger) || operatorBodyFollowsEngine(passenger);
    }

    protected boolean operatorControlsRotation(Entity passenger) {
        return isSupportedDirectOperator(passenger);
    }

    protected boolean operatorControlsMovement(Entity passenger) {
        return operatorControlsRotation(passenger);
    }

    protected boolean operatorBodyFollowsEngine(Entity passenger) {
        return operatorControlsRotation(passenger);
    }

    public float getPassengerViewYawLimit(Entity passenger) {
        return 180.0F;
    }

    public float getPassengerViewPitchLimit(Entity passenger) {
        return 90.0F;
    }

    public void setMovementInputForward(float forward) {
        drive.setForwardInput(forward);
    }

    public void setMovementInput(float forward, float steering) {
        drive.setInput(forward, steering);
    }

    protected boolean isSupportedDirectOperator(Entity entity) {
        return SiegeCrew.supportsDirectOperator(entity);
    }

    @Override
    public boolean canOperate(LivingEntity operator) {
        return isOperational() && crew.canOperate(operator);
    }

    @Override
    public boolean mountOperator(LivingEntity operator) {
        return crew.mount(operator);
    }

    @Override
    public void dismountOperator(LivingEntity operator) {
        crew.dismount(operator);
    }

    @Override
    public boolean isOperator(LivingEntity operator) {
        return crew.isOperator(operator);
    }

    @Override
    public void setOperatorMovement(LivingEntity operator, float forward, float steering) {
        crew.setMovement(operator, forward, steering);
    }

    @Override
    public void setOperatorAim(LivingEntity operator, float yaw, float pitch) {
        if (!isOperator(operator)) {
            return;
        }

        turnTowardsPitch(pitch);
        if (usesIndependentAimYaw()) {
            turnTowardsYaw(yaw);
        }
    }

    @Override
    public void clearOperatorInput(LivingEntity operator) {
        crew.setMovement(operator, 0.0F, 0.0F);
    }

    @Override
    public SiegeOperationState getOperationState() {
        return weapon.operationState(loading.active());
    }

    public float getMovementInputForward() {
        return drive.forwardInput();
    }

    public float getMovementInputSteering() {
        return drive.steeringInput();
    }

    public boolean isDebugAutoDriving() {
        return drive.debugAutoDriving();
    }

    public void setDebugAutoDriving(boolean enabled) {
        drive.setDebugAutoDriving(enabled);
    }

    public double getDebugAutoDriveVelocity() {
        return SiegeworksServerConfig.getMovementSpeed(getType(), false);
    }

    public double getDebugAutoDriveAcceleration() {
        return SiegeworksServerConfig.getMovementAcceleration(getType(), false);
    }

    public double getCurrentDriveSpeed() {
        return this.entityData.get(DRIVE_SPEED);
    }

    public void setCurrentDriveSpeed(double currentDriveSpeed) {
        this.entityData.set(DRIVE_SPEED, (float) currentDriveSpeed);
    }

    public float getCurrentSteeringSpeed() {
        return this.entityData.get(STEERING_SPEED);
    }

    public void setCurrentSteeringSpeed(float steeringSpeed) {
        this.entityData.set(STEERING_SPEED, Math.max(0.0F, steeringSpeed));
    }

    public void reportDriverYaw(float yaw) {
        drive.reportDriverYaw(yaw, tickCount);
    }

    public OptionalDouble freshDriverYaw() {
        return drive.freshDriverYaw(tickCount);
    }

    public int getClientSteeringIdleTicks() {
        return drive.clientSteeringIdleTicks();
    }

    public void setClientSteeringIdleTicks(int ticks) {
        drive.setClientSteeringIdleTicks(ticks);
    }

    public void applyClientPredictedYaw(float yaw) {
        aiming.applyClientPredictedYaw(yaw);
    }

    public final void commitInterpolatedRotation(float yaw, float pitch) {
        setRot(yaw, pitch);
    }

    @Override
    public LivingEntity getControllingPassenger() {
        return crew.controllingPassenger();
    }

    @Nullable
    public Entity getMovementControllerPassenger() {
        return crew.movementController();
    }

    public boolean shouldRiderSit() {
        return false;
    }

    @Override
    public boolean isControlledByLocalInstance() {
        return false;
    }

    public void onSiegeTick(ServerLevel serverLevel) {
    }

    public void onAttack(ServerLevel serverLevel) {
    }

    public void onLoadingStart(ServerLevel serverLevel) {
    }

    public void onLoadComplete(ServerLevel serverLevel) {
    }

    protected void onWindingComplete(ServerLevel serverLevel) {
    }

    public SoundEvent getMoveSound() {
        return getSoundProfile().movement().sound();
    }

    public SoundEvent getReloadSound() {
        return getSoundProfile().reload().sound();
    }

    public SoundEvent getShootSound() {
        return getSoundProfile().firing().sound();
    }

    public SoundEvent getAttackSound() {
        return getSoundProfile().attack().sound();
    }

    public abstract void triggerAnimation(String animationName);

    public abstract void stopAnimation(String animationName);

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (TRACKED_YAW.equals(key) && level().isClientSide && !tickingOnClient) {
            aiming.onServerYaw();
        }
    }

    @Override
    public void tick() {
        tickingOnClient = level().isClientSide;
        try {
            tickSiege();
        } finally {
            tickingOnClient = false;
        }
    }

    private void tickSiege() {
        if (level().isClientSide) {
            aiming.capturePreviousRenderState();
        }

        if (!isFullyBuilt()) {
            super.tick();
            holdConstructionHeading();
            if (level() instanceof ServerLevel) {
                durability.tickHealth();
            }
            return;
        }
        setNoGravity(false);
        super.tick();
        if (!isAlive()) return;
        if (!level().isClientSide) {
            durability.tickLoad();
            if (!isAlive()) return;
        }
        if (collisionGroups().isEmpty()) {
            StructureCollisionSystem.unregister(this);
        } else {
            StructureCollisionSystem.register(this);
        }
        boolean localControl = aiming.hasLocalPlayerControl();
        interpolation.tick(localControl || clientRotationIsAimed());

        drive.updateWheels(this);

        if (!(this.level() instanceof ServerLevel serverLevel)) {
            aiming.tickClient(localControl);
            return;
        }

        durability.tickHealth();
        finish.tick(serverLevel);
        deployment.tick();
        capture.tick(serverLevel);
        if (tickCount % ABANDONMENT_CHECK_INTERVAL_TICKS == 0) {
            releaseIfAbandoned(serverLevel, System.currentTimeMillis());
        }

        aiming.updateFromController();
        if (usesSiegeMovement()) {
            if (tickCount % UNSTICK_INTERVAL_TICKS == 0) {
                SiegeTerrainCollision.unstick(this);
            }
            SiegeMovementPhysics.updateSiegeVelocity(this);
        }

        aiming.updateServerEntityRotation();
        if (weapon.tickTimers()) {
            onWindingComplete(serverLevel);
        }
        maintenance.tick();
        loading.tick(serverLevel);
        loading.tickVisualReloadSound(serverLevel);
        audio.tickMovement(serverLevel, getMoveSoundIntervalTicks());

        onSiegeTick(serverLevel);
        setPicked(getFirstPassenger() != null);
    }

    @Override
    public void remove(RemovalReason reason) {
        if (reason == RemovalReason.KILLED && level() instanceof ServerLevel && !isRemoved() && isFullyBuilt()) {
            maintenance.dropWreckage();
        }
        StructureCollisionSystem.unregister(this);
        deployment.onRemoved(reason);
        capture.stop();
        super.remove(reason);
    }

    @Override
    //? if <1.21 {
    /*public void lerpTo(double x, double y, double z, float yaw, float pitch, int interpolationSteps, boolean teleport) {
    *///?} else {
    public void lerpTo(double x, double y, double z, float yaw, float pitch, int interpolationSteps) {
    //?}
        interpolation.queue(x, y, z, yaw, pitch, interpolationSteps);
    }

    protected float getPassengerAimTargetYaw(Player player) {
        return player.getYRot();
    }

    protected float getPassengerAimTargetPitch(Player player) {
        return level().isClientSide && player.isLocalPlayer() && usesIndependentAimPitch()
                ? aiming.clientPitchTarget() : player.getXRot();
    }

    protected boolean shouldPlayLoadingSoundOnStart() {
        return true;
    }

    protected boolean shouldLoopReloadSoundDuringVisualReload() {
        return false;
    }

    protected int getVisualReloadSoundIntervalTicks() {
        return 20;
    }

    protected String getCooldownStatusKey() {
        return "siege.loading.state.recovering";
    }

    protected void completeLoadingAction(ServerLevel serverLevel, Player player, InteractionHand hand, int stageIndex) {
    }

    protected void onLoadingActionTick(ServerLevel serverLevel, Player player, InteractionHand hand,
                                       int elapsedTicks, int totalTicks) {
    }

    protected void onLoadingActionCancelled() {
    }

    protected double getReloadServiceRange() {
        return 9.0;
    }

    protected int getMoveSoundIntervalTicks() {
        return 18;
    }

    protected void playReloadSound(ServerLevel serverLevel) {
        SiegeSoundProfile.SoundCue cue = getSoundProfile().reload();
        audio.playNearby(serverLevel, getReloadSound(), cue.range(), cue.volume());
    }

    protected void playShootSound(ServerLevel serverLevel) {
        SiegeSoundProfile.SoundCue cue = getSoundProfile().firing();
        audio.playNearby(serverLevel, getShootSound(), cue.range(), cue.volume());
    }

    protected void playAttackSound(ServerLevel serverLevel) {
        SiegeSoundProfile.SoundCue cue = getSoundProfile().attack();
        audio.playNearby(serverLevel, getAttackSound(), cue.range(), cue.volume());
    }

    @Override
    protected void removePassenger(Entity passenger) {
        boolean controlledMovement = shouldPassengerControlMovement(passenger);
        super.removePassenger(passenger);
        aiming.passengerRemoved();

        if (controlledMovement) {
            crew.stopAfterControllerRemoved();

            if (level().isClientSide) {
                resetClientInterpolation();
            }
        }
    }

    protected final void resetClientInterpolation() {
        interpolation.reset();
    }

    @Override
    protected void positionRider(Entity entity, MoveFunction moveFunction) {
        SiegePassengerPhysics.updatePassengerState(this, entity);
        if (this.hasPassenger(entity)) {
            Vec3 seat = position().add(SiegePassengerPhysics.rotatedSeatOffset(this, entity));
            if (isDraftMount(entity)) {
                seat = SiegePassengerPhysics.positionMount(this, entity, seat);
            }
            moveFunction.accept(entity, seat.x, seat.y, seat.z);
        }
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (source.is(DamageTypes.ON_FIRE)) {
            amount = (float) (getMaxHealth() * SiegeProfileCatalogs.ENGINES.forEntity(getType()).burnRate());
        }
        Entity attacker = source.getEntity();
        ServerLevel serverLevel = level() instanceof ServerLevel server ? server : null;

        if (attacker == null || serverLevel == null) {
            return applySiegeDamage(source, amount, serverLevel);
        }

        if (attacker instanceof Player player && source.getDirectEntity() == player
                && isConstructionHammer(player.getMainHandItem())) {
            maintenance.handleHammerHit(player, serverLevel);
            return false;
        }

        if (attacker instanceof Player player && player.isCreative()
                && source.getDirectEntity() == player) {
            audio.playDamage(serverLevel, true);
            this.discard();
            return true;
        }

        SiegeAttackPolicy.Result attack = SiegeAttackPolicy.evaluate(
                source,
                amount,
                SiegeProfileCatalogs.ENGINES.forEntity(this.getType()).damageRules());
        if (!attack.accepted()) {
            return false;
        }

        return applySiegeDamage(source, attack.amount(), serverLevel);
    }

    private boolean applySiegeDamage(DamageSource source, float amount, @Nullable ServerLevel serverLevel) {
        boolean wasAlive = isAlive();
        boolean damaged = super.hurt(source, me.mss1r.axiomata.ballistics.damage.StructureDamage.amount(this, source, amount));
        clearVanillaHurtVisuals();
        if (damaged && serverLevel != null) {
            if (wasAlive && isDeadOrDying()) {
                SiegeEvents.DESTROYED.invoker().accept(new SiegeEvents.Action(this, source.getEntity(), getOwnerUuid(), null));
            }
            audio.playDamage(serverLevel, isDeadOrDying() || getHealth() <= 0.0F);
        }
        return damaged;
    }

    @Override
    public void animateHurt(float yaw) {
    }

    @Override
    public void handleEntityEvent(byte id) {
        if (id == 2 || id == 33) {
            clearVanillaHurtVisuals();
            return;
        }
        super.handleEntityEvent(id);
    }

    private void clearVanillaHurtVisuals() {
        this.hurtTime = 0;
        this.hurtDuration = 0;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource damageSource) {
        return null;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return null;
    }

    public void openMaintenanceScreen(ServerPlayer player) {
        maintenance.openScreen(player);
    }

    public void handleMaintenanceAction(ServerPlayer player, int action) {
        if (!player.isSpectator() && isConstructionHammer(player.getMainHandItem())) {
            maintenance.handleAction(player, action);
        }
    }

    public boolean needsMaintenanceRepair() {
        return maintenance.needsRepair();
    }

    public boolean hasMaintenanceRepairMaterials(Container materials) {
        return maintenance.hasRepairMaterials(materials);
    }

    public boolean repairFromMaintenanceWorker(LivingEntity worker, Container materials) {
        return maintenance.repairFromWorker(worker, materials);
    }

    public boolean canStartAutomatedDismantling(LivingEntity worker) {
        return maintenance.canStartAutomatedDismantling(worker);
    }

    public boolean startAutomatedDismantling(LivingEntity worker) {
        return maintenance.startAutomatedDismantling(worker);
    }

    public void cancelAutomatedDismantling() {
        maintenance.cancelAutomatedDismantling();
    }

    public boolean performAutomatedDismantleHit(LivingEntity worker) {
        return performAutomatedDismantleHit(worker, null);
    }

    public boolean performAutomatedDismantleHit(LivingEntity worker, @org.jetbrains.annotations.Nullable Container refundTarget) {
        return maintenance.performAutomatedDismantleHit(worker, refundTarget);
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (!(this.level() instanceof ServerLevel serverLevel) || hand != InteractionHand.MAIN_HAND) {
            return super.interact(player, hand);
        }

        if (!isFullyBuilt()) return InteractionResult.PASS;
        ItemStack held = player.getItemInHand(hand);
        if (isOnFire() && held.is(Items.WATER_BUCKET)) {
            clearFire();
            playSound(SoundEvents.FIRE_EXTINGUISH, 1.0F, 1.0F);
            if (!player.getAbilities().instabuild) {
                player.setItemInHand(hand, new ItemStack(Items.BUCKET));
            }
            return InteractionResult.SUCCESS;
        }

        if (held.is(Items.FLINT_AND_STEEL) && requestDebugInstantFire(player)) {
            return InteractionResult.SUCCESS;
        }

        if (held.is(Items.COMPASS) && requestDebugAutoDrive(player)) {
            return InteractionResult.SUCCESS;
        }

        if (isConstructionHammer(held) && player instanceof ServerPlayer serverPlayer) {
            openMaintenanceScreen(serverPlayer);
            return InteractionResult.SUCCESS;
        }

        if (isDismantling()) {
            player.displayClientMessage(Component.translatable("message.siegeworks.maintenance.dismantling"), true);
            return InteractionResult.SUCCESS;
        }

        if (!SiegeAccess.allows(player, this, SiegeAccess.Action.USE)) {
            if (!held.isEmpty() || player.isShiftKeyDown()) {
                player.displayClientMessage(Component.translatable("message.siegeworks.access.denied"), true);
                return InteractionResult.FAIL;
            }
            SiegeCaptureController.Refusal refusal = capture.refusal(player);
            if (refusal != null) {
                player.displayClientMessage(refusal.message(), true);
                return InteractionResult.FAIL;
            }
            return boardForCapture(player);
        }

        InteractionResult finishResult = finish.interact(player, hand, serverLevel);
        if (finishResult != null) return finishResult;

        InteractionResult horseResult = towing.interact(player, hand, serverLevel);
        if (horseResult != null) return horseResult;

        return handleSiegeInteraction(player, hand, serverLevel);
    }

    private static boolean isConstructionHammer(ItemStack stack) {
        return stack.is(BlueprintTags.CONSTRUCTION_HAMMERS);
    }

    protected abstract InteractionResult handleSiegeInteraction(Player player, InteractionHand hand, ServerLevel serverLevel);

    public double getPassengersRidingOffset() {
        return 1.0D;
    }

    @Override
    public boolean dismountsUnderwater() {
        return true;
    }

    @Override
    public boolean canFreeze() {
        return false;
    }

    //? if <1.21 {
    /*// A machine does not drown; on 1.21 the vanilla can_breathe_under_water tag says so.
    @Override
    public boolean canBreatheUnderwater() {
        return true;
    }
    *///?}

    @Override
    public boolean canBeAffected(MobEffectInstance effect) {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    protected boolean usesSiegeMovement() {
        return true;
    }

    @Override
    protected void pushEntities() {
        if (collisionGroups().isEmpty()) {
            super.pushEntities();
        }
    }

    @Override
    public List<CollisionGroup> collisionGroups() {
        return List.of();
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        if (collisionGroups().isEmpty()) {
            return super.getBoundingBoxForCulling();
        }
        AABB modelBounds = StructureCollisionSystem.worldBounds(this);
        return modelBounds == null
                ? super.getBoundingBoxForCulling()
                : super.getBoundingBoxForCulling().minmax(modelBounds).inflate(0.25D);
    }

    @Override
    public StructureTransform collisionTransform() {
        return collisionTransformAt(getX(), getY(), getZ(), getVisualRotationYInDegrees());
    }

    @Override
    public StructureTransform previousCollisionTransform() {
        return collisionTransformAt(xo, yo, zo, yBodyRotO);
    }

    @Override
    public List<CollisionGroup> supportContactGroups() {
        // Keep this out of solidCollisionGroups or players hit an invisible wall between the wheels.
        double halfWidth = getBbWidth() * .5D;
        var footing = CollisionGroup.fixed("wheel_footing", new CollisionShape(
                Vec3.ZERO, List.of(CollisionPart.axisAligned(
                        new AABB(-halfWidth, 0, -halfWidth, halfWidth, .01D, halfWidth)))));
        return List.of(footing);
    }

    @Override
    public void rotateWithSupport(float yawDelta) {
        // Unfinished frames read tracked yaw every tick. Rotate that too or they snap back.
        CollidableStructure.super.rotateWithSupport(yawDelta);
        setTrackedYaw(getTrackedYaw() + yawDelta);
        lastRiderYaw += yawDelta;
    }

    private StructureTransform collisionTransformAt(double x, double y, double z, float yaw) {
        return new StructureTransform(x, y, z, towing.collisionYaw(yaw));
    }

    @Override
    public boolean canBeCollidedWith() {
        return isFullyBuilt() && collisionGroups().isEmpty() && super.canBeCollidedWith();
    }

    @Override
    public boolean showVehicleHealth() {
        return false;
    }

    @Override
    public boolean isEffectiveAi() {
        return false;
    }

    @Override
    public Iterable<ItemStack> getArmorSlots() {
        return List.of();
    }

    @Override
    public ItemStack getItemBySlot(EquipmentSlot slot) {
        return ItemStack.EMPTY;
    }

    @Override
    public void setItemSlot(EquipmentSlot slot, ItemStack stack) {
    }

    @Override
    public HumanoidArm getMainArm() {
        return HumanoidArm.RIGHT;
    }

    @Override
    public ItemStack getPickResult() {
        Item deploymentItem = SiegeDeploymentItemLookup.forEntity(this.getType());
        return deploymentItem == null ? ItemStack.EMPTY : new ItemStack(deploymentItem);
    }

    @Override
    public Vec3 getDismountLocationForPassenger(LivingEntity passenger) {
        Vec3 offset = SiegePassengerPhysics.rotatedSeatOffset(this, passenger);
        return new Vec3(getX() + offset.x, getY() + offset.y, getZ() + offset.z);
    }

    public double getVelocity(Entity entity) {
        return SiegeworksServerConfig.getMovementSpeed(getType(), isDraftMount(entity));
    }

    public double getDriveAcceleration(Entity operator) {
        return SiegeworksServerConfig.getMovementAcceleration(getType(), isDraftMount(operator));
    }

    public double getDriveDeceleration(Entity operator) {
        return SiegeworksServerConfig.getMovementDeceleration(getType(), isDraftMount(operator));
    }

    /** Deceleration when nothing drives the engine, independent of team strength. */
    public final double getRollingDeceleration() {
        return SiegeworksServerConfig.getMovementDeceleration(getType(), false);
    }

    public double getReverseSpeedMultiplier() {
        return SiegeworksServerConfig.getReverseSpeedMultiplier(getType());
    }

    public float getSteeringSpeedDegrees(Entity operator) {
        return (float) SiegeworksServerConfig.getSteeringSpeedDegrees(getType(), isDraftMount(operator));
    }

    public float getPivotSteeringSpeedDegrees(Entity operator) {
        return getSteeringSpeedDegrees(operator) * 0.65F;
    }

    public double getBaseDamage() {
        return SiegeProfileCatalogs.ENGINES.forEntity(getType()).baseDamage();
    }

    @Override
    public me.mss1r.axiomata.ballistics.profile.ImpactMaterialProfile impactMaterial(Vec3 contact) {
        return SiegeProfileCatalogs.ENGINES.forEntity(getType()).impactMaterial();
    }

    @Override
    public double impactSolidVolumeM3() {
        double volume = 0;
        for (var group : solidCollisionGroups()) for (var part : group.parts()) {
            var box = part.box();
            volume += box.getXsize() * box.getYsize() * box.getZsize();
        }
        return Math.max(1e-6, volume);
    }

    public ScattershotProfile getScattershotProfile() {
        return SiegeProfileCatalogs.ENGINES.forEntity(this.getType()).scattershot();
    }

    protected int getLoadingRequirementTicks(String stageKey) {
        return SiegeworksServerConfig.getLoadingRequirementTicks(getType(), stageKey);
    }

    /** Launch speed in blocks per tick, converted from the profile's metres per second. */
    public double getLaunchSpeed() {
        return SiegeProfileCatalogs.ENGINES.forEntity(this.getType()).muzzleVelocity() / 20.0D;
    }

    public float getAccuracyMultiplier() {
        return SiegeProfileCatalogs.ENGINES.forEntity(this.getType()).accuracyMultiplier();
    }

    private void holdConstructionHeading() {
        float yaw = getTrackedYaw();
        setYRot(yaw);
        yRotO = yaw;
        setYHeadRot(yaw);
        yHeadRotO = yaw;
        setYBodyRot(yaw);
        yBodyRotO = yaw;
        lastRiderYaw = yaw;
    }

    @Override
    public boolean mayWork(Player builder) {
        return SiegeAccess.allows(builder, this, SiegeAccess.Action.REPAIR);
    }

    protected static Ballistics.Flight ballisticFlight(EntityType<?> projectile) {
        ProjectilePhysicsProfile physics = SiegeProfileCatalogs.PROJECTILES.forEntity(projectile);
        return Ballistics.Flight.ballistic(physics.airDrag(physics.diameterOf(projectile)));
    }
}
