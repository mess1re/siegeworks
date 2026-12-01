package me.mss1r.siegeworks.entity.siege;

import java.util.ArrayList;
import java.util.List;
import me.mss1r.axiomata.blueprint.api.BlueprintTags;
import me.mss1r.axiomata.collision.CollisionGroup;
import me.mss1r.axiomata.collision.CollisionPose;
import me.mss1r.axiomata.collision.CollisionShape;
import me.mss1r.axiomata.collision.StructureTransform;
import me.mss1r.axiomata.collision.StructureCollisionResolver;
import me.mss1r.axiomata.collision.system.StructureMotionSystem;
import me.mss1r.siegeworks.entity.base.AbstractSiegeEntity;
import me.mss1r.siegeworks.gameplay.audio.SiegeSoundProfile;
import me.mss1r.siegeworks.gameplay.collision.generated.GeneratedCargoWagonShapes;
import me.mss1r.siegeworks.gameplay.ownership.SiegeAccess;
import me.mss1r.siegeworks.gameplay.towing.NavalCannonRampPath;
import me.mss1r.siegeworks.gameplay.towing.DraftHarness;
import me.mss1r.siegeworks.gameplay.towing.TowShafts;
import me.mss1r.siegeworks.gameplay.towing.TowingProfile;
import me.mss1r.siegeworks.gameplay.towing.WagonLoadingGear;
import me.mss1r.siegeworks.platform.MinecraftVersionCompat;
import me.mss1r.siegeworks.registry.SiegeworksSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import software.bernie.geckolib.animatable.GeoEntity;
//? if <1.21 {
/*import software.bernie.geckolib.core.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.core.animation.AnimatableManager;
import software.bernie.geckolib.core.animation.AnimationController;
import software.bernie.geckolib.core.animation.RawAnimation;
import software.bernie.geckolib.core.object.PlayState;
*///?} else {
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.animation.PlayState;
//?}
import software.bernie.geckolib.util.GeckoLibUtil;

public final class CargoWagonEntity extends AbstractSiegeEntity implements GeoEntity {
    private static final TowingProfile TOWING = TowingProfile.drawnFromFront(63.0D / 16.0D).turningAbout(1.25D);
    private static final float WINCH_STEP = 1.0F / 180.0F;
    private static final String SELECTED_GUN = "SiegeworksWagonCargo";
    private static final String SELECTING_PLAYER = "SiegeworksWagonOperator";
    private static final EntityDataAccessor<Boolean> RAMPS =
            SynchedEntityData.defineId(CargoWagonEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> LOADING_GEAR_TICKS =
            SynchedEntityData.defineId(CargoWagonEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> WINDING =
            SynchedEntityData.defineId(CargoWagonEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Float> PROGRESS =
            SynchedEntityData.defineId(CargoWagonEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> STEERING =
            SynchedEntityData.defineId(CargoWagonEntity.class, EntityDataSerializers.FLOAT);
    private static final RawAnimation TURN = RawAnimation.begin().thenLoop("winch_turn");
    private static final SiegeSoundProfile SOUNDS = SiegeSoundProfile.defaults()
            .withMovementSound(SiegeworksSounds.SIEGE_ENGINE_MOVE.get()).withMovementRange(30.0D);

    private final AnimatableInstanceCache animationCache = GeckoLibUtil.createInstanceCache(this);
    private final SimpleContainer storage = new SimpleContainer(27) {
        @Override
        public boolean stillValid(Player player) {
            return CargoWagonEntity.this.isAlive() && !loadingGearActive() && cargo() == null
                    && player.distanceToSqr(CargoWagonEntity.this) < 25.0D
                    && SiegeAccess.allows(player, CargoWagonEntity.this, SiegeAccess.Action.USE);
        }

        @Override
        public boolean canPlaceItem(int slot, ItemStack stack) {
            return !loadingGearActive() && cargo() == null;
        }
    };
    @Nullable
    private Player winchOperator;
    private boolean unloading;
    private float previousProgress;
    private float previousSteering;
    private float currentProgress;
    private float currentSteering;
    public enum Wheel {
        FRONT_LEFT("wheel_front_left", true, 21), FRONT_RIGHT("wheel_front_right", true, -21),
        REAR_LEFT("wheel_rear_left", false, 21), REAR_RIGHT("wheel_rear_right", false, -21);

        public final String bone;
        private final boolean steers;
        private final Vec3 hub;

        Wheel(String bone, boolean steers, int lateralPixels) {
            this.bone = bone;
            this.steers = steers;
            this.hub = new Vec3(lateralPixels / 16.0D, 10 / 16.0D, steers ? 1.25D : -1.25D);
        }
    }

    private final float[] wheelAngles = new float[Wheel.values().length];
    private final float[] previousWheelAngles = new float[Wheel.values().length];
    private StructureTransform lastWheelFrame;
    private int previousGearTick;
    private int currentGearTick;

    public CargoWagonEntity(EntityType<? extends LivingEntity> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return LivingEntity.createLivingAttributes().add(Attributes.MAX_HEALTH, 100.0D)
                .add(Attributes.MOVEMENT_SPEED, 0.035D).add(Attributes.KNOCKBACK_RESISTANCE, 240.0D);
    }

    @Override
    //? if <1.21 {
    /*protected void defineSynchedData() {
        super.defineSynchedData();
        SynchedEntityData data = entityData;
    *///?} else {
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        var data = builder;
    //?}
        data.define(RAMPS, false);
        data.define(LOADING_GEAR_TICKS, 0);
        data.define(WINDING, false);
        data.define(PROGRESS, 0.0F);
        data.define(STEERING, 0.0F);
    }

    public boolean rampsDeployed() {
        return entityData.get(RAMPS) && entityData.get(LOADING_GEAR_TICKS) == WagonLoadingGear.DURATION;
    }

    private boolean loadingGearActive() {
        return entityData.get(RAMPS) || entityData.get(LOADING_GEAR_TICKS) != 0;
    }

    private boolean loadingGearMoving() {
        return loadingGearActive() && !rampsDeployed();
    }

    public float renderedLoadingGearTick(float partialTick) {
        return Mth.lerp(partialTick, previousGearTick, currentGearTick);
    }

    @Override
    public double getVelocity(Entity operator) {
        double speed = super.getVelocity(operator) * loadSpeedFactor();
        if (!isDraftMount(operator)) return speed;
        double uphill = (operator.getY() - getY()) * Math.signum(getMovementInputForward());
        return speed / (1 + Mth.clamp(uphill, 0, 1) * (2 - loadSpeedFactor()));
    }

    private double loadSpeedFactor() {
        return cargo() != null ? 0.65D : storage.isEmpty() ? 1.0D : 0.85D;
    }

    @Override
    public double getDriveAcceleration(Entity operator) {
        double load = loadSpeedFactor();
        return super.getDriveAcceleration(operator) * load * load;
    }

    @Override
    public double getDriveDeceleration(Entity operator) {
        double load = loadSpeedFactor();
        return super.getDriveDeceleration(operator) * load * load;
    }

    public float frontAxleAngle() {
        return entityData.get(STEERING);
    }

    public void setFrontAxleAngle(float angle) {
        entityData.set(STEERING, Mth.clamp(angle, -35, 35));
    }

    public double draftLeadLength() {
        return -TOWING.mountOffset().z - GeneratedCargoWagonShapes.FRONT.pivot().z;
    }

    public double wheelbase() {
        return GeneratedCargoWagonShapes.FRONT.pivot().z + TOWING.pivotOffset().z;
    }

    public boolean frontAxleFits(float previousAngle) {
        var shape = GeneratedCargoWagonShapes.FRONT;
        var before = List.of(new CollisionGroup("front", shape, frontSteeringPose(previousAngle)));
        var after = List.of(new CollisionGroup("front", shape, frontSteeringPose(frontAxleAngle())));
        var frame = collisionTransform();
        AABB bounds = StructureCollisionResolver.worldBounds(frame, after);
        for (var obstacle : level().getBlockCollisions(this, bounds)) {
            for (AABB box : obstacle.toAabbs()) {
                AABB inside = box.deflate(0.001);
                if (StructureCollisionResolver.intersects(frame, after, inside, 0)
                        && !StructureCollisionResolver.intersects(frame, before, inside, 0)) return false;
            }
        }
        return true;
    }

    @Override
    protected boolean usesReinSteering() {
        return true;
    }

    public float renderedSteering(float partialTick) {
        return Mth.lerp(partialTick, previousSteering, level().isClientSide ? currentSteering : entityData.get(STEERING));
    }

    public float renderedWheelRotation(Wheel wheel, float partialTick) {
        return Mth.rotLerp(partialTick, previousWheelAngles[wheel.ordinal()], wheelAngles[wheel.ordinal()]);
    }

    private void updateRollingWheels() {
        StructureTransform frame = collisionTransform();
        var oldAxle = frontSteeringPose(previousSteering);
        var newAxle = frontSteeringPose(currentSteering);
        for (Wheel wheel : Wheel.values()) {
            int i = wheel.ordinal();
            previousWheelAngles[i] = wheelAngles[i];
            if (lastWheelFrame == null) continue;
            Vec3 before = lastWheelFrame.toWorld(wheel.steers ? oldAxle.toStructure(wheel.hub) : wheel.hub);
            Vec3 after = frame.toWorld(wheel.steers ? newAxle.toStructure(wheel.hub) : wheel.hub);
            Vec3 displacement = after.subtract(before);
            if (displacement.horizontalDistanceSqr() >= 1) continue;
            float yaw = Mth.rotLerp(0.5F, lastWheelFrame.yawDegrees(), frame.yawDegrees());
            if (wheel.steers) yaw -= (previousSteering + currentSteering) * 0.5F;
            double roll = displacement.z * Math.cos(Math.toRadians(yaw)) - displacement.x * Math.sin(Math.toRadians(yaw));
            wheelAngles[i] = Mth.wrapDegrees(wheelAngles[i] - (float) Math.toDegrees(roll / (10 / 16.0D)));
        }
        lastWheelFrame = frame;
    }

    public NavalCannonRampPath.Pose cargoPose(float partialTick) {
        return NavalCannonRampPath.at(Mth.lerp(partialTick, previousProgress, level().isClientSide ? currentProgress : entityData.get(PROGRESS)));
    }

    @Nullable
    public NavalCannonEntity cargo() {
        for (Entity rider : getPassengers()) {
            if (rider instanceof NavalCannonEntity gun) return gun;
        }
        return null;
    }

    @Override
    public boolean allowsDraftMountAlongside(Entity passenger) {
        return passenger instanceof NavalCannonEntity && !loadingGearActive();
    }

    @Override
    @Nullable
    public TowingProfile towingProfile() {
        return loadingGearActive() ? null : TOWING;
    }

    @Override
    protected Vec3 steeredDraftOffset(Vec3 offset) {
        Vec3 seat = frontSteeringPose(level().isClientSide ? currentSteering : frontAxleAngle())
                .toStructure(new Vec3(offset.x, offset.y, -offset.z));
        return new Vec3(seat.x, seat.y, -seat.z);
    }

    @Override
    protected float draftMountYawOffset() {
        return -(level().isClientSide ? currentSteering : frontAxleAngle());
    }

    @Override
    public float previousDraftMountYaw() {
        return yBodyRotO - previousSteering;
    }

    @Override
    protected boolean operatorControlsMovement(Entity passenger) {
        return !loadingGearActive() && super.operatorControlsMovement(passenger);
    }

    @Override
    protected boolean operatorControlsRotation(Entity passenger) {
        return !loadingGearActive() && super.operatorControlsRotation(passenger);
    }

    @Override
    protected Vec3 getOperatorOffset(Entity entity) {
        return new Vec3(0.0D, 0.0D, -4.55D);
    }

    @Override
    protected void positionRider(Entity rider, MoveFunction move) {
        if (rider instanceof NavalCannonEntity gun) {
            NavalCannonRampPath.Pose pose = NavalCannonRampPath.at(entityData.get(PROGRESS));
            Vec3 position = cargoPosition(pose);
            move.accept(gun, position.x, position.y, position.z);
            gun.applyYaw(collisionTransform().yawDegrees());
            // The cargo does not tick its own movement while it rides the wagon.
            gun.yBodyRotO = gun.yHeadRotO = gun.yRotO = previousCollisionTransform().yawDegrees();
        } else {
            super.positionRider(rider, move);
        }
    }

    private Vec3 cargoPosition(NavalCannonRampPath.Pose pose) {
        return collisionTransform().toWorld(new Vec3(0.0D, pose.height(), -pose.depth()));
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (level() instanceof ServerLevel level && hand == InteractionHand.MAIN_HAND && isFullyBuilt()
                && !isDismantling() && SiegeAccess.allows(player, this, SiegeAccess.Action.USE)) {
            ItemStack held = player.getItemInHand(hand);
            if (loadingGearMoving()) return tell(player, "gear_moving");
            if (held.is(Items.LEAD) && rampsDeployed()) {
                return attachSelectedGun(level, player, held);
            }
            if (held.is(BlueprintTags.CONSTRUCTION_HAMMERS) && (!storage.isEmpty() || cargo() != null)) {
                return tell(player, "unload_first");
            }
        }
        return super.interact(player, hand);
    }

    @Override
    protected InteractionResult handleSiegeInteraction(Player player, InteractionHand hand, ServerLevel level) {
        if (!isFullyBuilt() || !player.getItemInHand(hand).isEmpty()) return InteractionResult.PASS;
        if (loadingGearMoving()) return tell(player, "gear_moving");
        Vec3 local = collisionTransform().toLocal(player.position());
        if (player.isShiftKeyDown() && (loadingGearActive() || local.z <= 1.8D)) return toggleRamps(level, player);
        if (rampsDeployed()) {
            if (cargo() == null) return tell(player, "use_lead");
            if (entityData.get(WINDING)) finishWinding();
            else {
                winchOperator = player;
                entityData.set(WINDING, true);
            }
            return InteractionResult.SUCCESS;
        }
        if (player.isShiftKeyDown() && local.z > 1.8D && getMovementControllerPassenger() == null
                && !isTowed() && canAddPassenger(player) && player.startRiding(this)) {
            setOperator(player);
            return InteractionResult.SUCCESS;
        }
        if (cargo() != null) return tell(player, "unload_first");
        player.openMenu(new SimpleMenuProvider((id, inventory, owner) -> ChestMenu.threeRows(id, inventory, storage),
                Component.translatable("container.siegeworks.cargo_wagon")));
        return InteractionResult.SUCCESS;
    }

    public static InteractionResult selectCargo(NavalCannonEntity gun, Player player, ItemStack lead) {
        if (!gun.isFullyBuilt() || gun.isPassenger() || gun.isVehicle() || gun.isDismantling()
                || !SiegeAccess.allows(player, gun, SiegeAccess.Action.USE)) return InteractionResult.PASS;
        MinecraftVersionCompat.editCustomData(lead, tag -> {
            tag.putUUID(SELECTED_GUN, gun.getUUID());
            tag.putUUID(SELECTING_PLAYER, player.getUUID());
        });
        return tell(player, "gun_selected");
    }

    private InteractionResult attachSelectedGun(ServerLevel level, Player player, ItemStack lead) {
        if (cargo() != null || !storage.isEmpty()) return tell(player, "unload_first");
        CompoundTag tag = MinecraftVersionCompat.customData(lead);
        if (!tag.hasUUID(SELECTED_GUN) || !tag.hasUUID(SELECTING_PLAYER)
                || !tag.getUUID(SELECTING_PLAYER).equals(player.getUUID())
                || !(level.getEntity(tag.getUUID(SELECTED_GUN)) instanceof NavalCannonEntity gun)) {
            return tell(player, "use_lead");
        }
        if (!gun.readyForWagon() || !SiegeAccess.allows(player, gun, SiegeAccess.Action.USE)) {
            return tell(player, "cargo_unavailable");
        }
        var entry = NavalCannonRampPath.at(0.0D);
        Vec3 offset = collisionTransform().toLocal(gun.position()).subtract(0.0D, entry.height(), -entry.depth());
        if (Math.abs(offset.x) > 1.0D || Math.abs(offset.y) > 0.5D || Math.abs(offset.z) > 1.5D
                || Math.abs(Mth.wrapDegrees(gun.getVisualRotationYInDegrees() - collisionTransform().yawDegrees())) > 45.0F) {
            return tell(player, "align_cargo");
        }
        if (!gun.startRiding(this, true)) return tell(player, "cargo_unavailable");
        MinecraftVersionCompat.editCustomData(lead, data -> {
            data.remove(SELECTED_GUN);
            data.remove(SELECTING_PLAYER);
        });
        unloading = false;
        entityData.set(PROGRESS, 0.0F);
        previousProgress = 0.0F;
        return tell(player, "start_winch");
    }

    private InteractionResult toggleRamps(ServerLevel level, Player player) {
        if (rampsDeployed()) {
            NavalCannonEntity gun = cargo();
            if (gun != null) {
                if (unloading || entityData.get(WINDING) || entityData.get(PROGRESS) > 0.0F) {
                    return tell(player, "finish_trip");
                }
                if (!releaseCargo(level, gun)) return tell(player, "clear_loading_area");
            }
            finishWinding();
            entityData.set(RAMPS, false);
            return InteractionResult.SUCCESS;
        }
        if (isTowed() || getMovementControllerPassenger() != null || !storage.isEmpty()) return tell(player, "park_first");
        if (getVisualHorizontalTravelSpeed() > 0.03D || !hasLoadingFooting(level) || !loadingAreaClear(level)) {
            return tell(player, "clear_loading_area");
        }
        setCurrentDriveSpeed(0.0D);
        setMovementInput(0.0F, 0.0F);
        setDeltaMovement(Vec3.ZERO);
        entityData.set(RAMPS, true);
        unloading = cargo() != null;
        return tell(player, unloading ? "start_winch" : "use_lead");
    }

    private boolean loadingAreaClear(ServerLevel level) {
        for (double depth = 2.0D; depth <= 7.5D; depth += 0.25D) {
            for (double lateral : new double[]{-0.5D, 0.0D, 0.5D}) {
                Vec3 point = collisionTransform().toWorld(new Vec3(lateral, 0.0D, -depth));
                BlockPos block = BlockPos.containing(point);
                if (!level.getWorldBorder().isWithinBounds(block) || !level.hasChunkAt(block)
                        || !spaceClear(level, point, 0.24D, 1.65D)) return false;
                if (lateral != 0.0D && !levelFootingAt(level, point)) return false;
            }
        }
        return true;
    }

    private boolean releaseCargo(ServerLevel level, NavalCannonEntity gun) {
        var frame = collisionTransform();
        Vec3 ground = frame.toWorld(new Vec3(0, 0, -NavalCannonRampPath.at(0).depth()));
        return gun.releaseOnGround(level, ground, frame.yawDegrees());
    }

    private boolean hasLoadingFooting(ServerLevel level) {
        for (double side : new double[]{-21.0D / 16.0D, 21.0D / 16.0D}) {
            for (double axle : new double[]{-1.25D, 1.25D}) {
                if (!levelFootingAt(level, collisionTransform().toWorld(new Vec3(side, 0.0D, axle)))) return false;
            }
        }
        return true;
    }

    private boolean levelFootingAt(ServerLevel level, Vec3 point) {
        AABB ground = new AABB(point.x - 0.10D, point.y - 0.10D, point.z - 0.10D,
                point.x + 0.10D, point.y + 0.02D, point.z + 0.10D);
        return level.getBlockCollisions(this, ground).iterator().hasNext();
    }

    private boolean spaceClear(ServerLevel level, Vec3 point, double radius, double height) {
        return !level.getBlockCollisions(this, new AABB(point.x - radius, point.y + 0.025D, point.z - radius,
                point.x + radius, point.y + height, point.z + radius)).iterator().hasNext();
    }

    private void finishWinding() {
        entityData.set(WINDING, false);
        winchOperator = null;
    }

    @Override
    protected boolean usesSiegeMovement() {
        return !loadingGearActive();
    }

    @Override
    public void tick() {
        float progress = entityData.get(PROGRESS);
        float steering = entityData.get(STEERING);
        previousProgress = level().isClientSide && tickCount > 1 ? currentProgress : progress;
        previousSteering = level().isClientSide && tickCount > 1 ? currentSteering : steering;
        currentProgress = progress;
        currentSteering = level().isClientSide && tickCount > 1 ? Mth.lerp(1 / 3.0F, previousSteering, steering) : steering;
        previousGearTick = currentGearTick;
        currentGearTick = entityData.get(LOADING_GEAR_TICKS);
        float lastBodyYaw = yBodyRot;
        super.tick();
        if (level().isClientSide && isTowed()) yBodyRotO = lastBodyYaw;
        if (level().isClientSide) updateRollingWheels();
        StructureMotionSystem.tickStructure(this);
    }

    @Override
    public void onSiegeTick(ServerLevel level) {
        int requested = entityData.get(RAMPS) ? WagonLoadingGear.DURATION : 0;
        int gearTick = entityData.get(LOADING_GEAR_TICKS);
        if (gearTick != requested) {
            entityData.set(LOADING_GEAR_TICKS, gearTick + Integer.signum(requested - gearTick));
        }
        if (!isTowed()) setFrontAxleAngle(Mth.approach(frontAxleAngle(), 0, 2));
        if (!entityData.get(WINDING)) return;
        NavalCannonEntity gun = cargo();
        Player operator = winchOperator;
        if (gun == null || operator == null || operator.level() != level || !operator.isAlive()
                || operator.distanceToSqr(this) > 30.25D || !SiegeAccess.allows(operator, this, SiegeAccess.Action.USE)
                || !SiegeAccess.allows(operator, gun, SiegeAccess.Action.USE)) {
            finishWinding();
            return;
        }
        float progress = Mth.clamp(entityData.get(PROGRESS) + (unloading ? -WINCH_STEP : WINCH_STEP), 0.0F, 1.0F);
        Vec3 position = cargoPosition(NavalCannonRampPath.at(progress));
        if (!level.hasChunkAt(BlockPos.containing(position)) || !spaceClear(level, position, 0.55D, 1.2D)) {
            finishWinding();
            tell(operator, "clear_loading_area");
            return;
        }
        if (unloading && progress <= 0 && !releaseCargo(level, gun)) {
            finishWinding();
            tell(operator, "clear_loading_area");
            return;
        }
        entityData.set(PROGRESS, progress);
        if (progress >= 1.0F && !unloading) {
            entityData.set(RAMPS, false);
            finishWinding();
        } else if (progress <= 0.0F && unloading) {
            unloading = false;
            finishWinding();
        }
    }

    @Override
    public List<CollisionGroup> collisionGroups() {
        return collisionGroups(level().isClientSide ? currentSteering : frontAxleAngle(), entityData.get(LOADING_GEAR_TICKS), false);
    }

    @Override
    public List<CollisionGroup> previousCollisionGroups() {
        return collisionGroups(previousSteering, level().isClientSide ? previousGearTick : currentGearTick, true);
    }

    private List<CollisionGroup> collisionGroups(float steering, float gearTick, boolean previous) {
        var shapes = new ArrayList<CollisionGroup>();
        shapes.add(CollisionGroup.fixed("body", GeneratedCargoWagonShapes.BODY));
        CollisionPose axle = frontSteeringPose(steering);
        shapes.add(new CollisionGroup("front", GeneratedCargoWagonShapes.FRONT, axle));
        addShaftCollision(shapes, axle, previous);
        shapes.add(loadingPart(WagonLoadingGear.Part.TAILGATE, GeneratedCargoWagonShapes.GATE, gearTick));
        shapes.add(loadingPart(WagonLoadingGear.Part.LEFT_RAMP, GeneratedCargoWagonShapes.RAMP_LEFT, gearTick));
        shapes.add(loadingPart(WagonLoadingGear.Part.RIGHT_RAMP, GeneratedCargoWagonShapes.RAMP_RIGHT, gearTick));
        return List.copyOf(shapes);
    }

    private void addShaftCollision(List<CollisionGroup> shapes, CollisionPose axle, boolean previous) {
        CollisionShape left = GeneratedCargoWagonShapes.SHAFT_LEFT;
        CollisionShape right = GeneratedCargoWagonShapes.SHAFT_RIGHT;
        var mount = getTowingMount();
        if (mount == null) {
            shapes.add(new CollisionGroup("shaft_left", left, axle));
            shapes.add(new CollisionGroup("shaft_right", right, axle));
            return;
        }

        StructureTransform frame = previous ? previousCollisionTransform() : collisionTransform();
        var sockets = DraftHarness.forMount(mount).shaftSeats(mount, previous ? 0 : 1, TowShafts.HALF_WIDTH).map(frame::toLocal);
        var roots = new TowShafts.Pair(left.pivot(), right.pivot()).map(axle::toStructure);
        TowShafts shafts = TowShafts.between(roots, sockets);
        shapes.add(shafts.left().collision("shaft_left"));
        shapes.add(shafts.right().collision("shaft_right"));
    }

    private static CollisionPose frontSteeringPose(float steering) {
        return CollisionPose.aroundY(GeneratedCargoWagonShapes.FRONT.pivot(), steering * Mth.DEG_TO_RAD);
    }

    private static CollisionGroup loadingPart(WagonLoadingGear.Part part, CollisionShape shape, float tick) {
        return new CollisionGroup(part.bone(), shape, part.at(tick).collisionPose(shape.pivot()));
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putBoolean("Ramps", entityData.get(RAMPS));
        tag.putInt("LoadingGearTicks", entityData.get(LOADING_GEAR_TICKS));
        tag.putBoolean("Unloading", unloading);
        tag.putFloat("CargoProgress", entityData.get(PROGRESS));
        tag.putFloat("FrontAxleAngle", frontAxleAngle());
        ListTag items = new ListTag();
        for (int slot = 0; slot < storage.getContainerSize(); slot++) {
            ItemStack stack = storage.getItem(slot);
            if (stack.isEmpty()) continue;
            CompoundTag item = MinecraftVersionCompat.writeItem(stack, level().registryAccess());
            item.putByte("Slot", (byte) slot);
            items.add(item);
        }
        tag.put("CargoItems", items);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        boolean opening = tag.getBoolean("Ramps");
        entityData.set(RAMPS, opening);
        currentGearTick = tag.contains("LoadingGearTicks", Tag.TAG_INT)
                ? Mth.clamp(tag.getInt("LoadingGearTicks"), 0, WagonLoadingGear.DURATION)
                : opening ? WagonLoadingGear.DURATION : 0;
        previousGearTick = currentGearTick;
        entityData.set(LOADING_GEAR_TICKS, currentGearTick);
        unloading = tag.getBoolean("Unloading");
        previousProgress = Mth.clamp(tag.getFloat("CargoProgress"), 0.0F, 1.0F);
        entityData.set(PROGRESS, previousProgress);
        setFrontAxleAngle(tag.getFloat("FrontAxleAngle"));
        currentSteering = previousSteering = frontAxleAngle();
        storage.clearContent();
        for (Tag entry : tag.getList("CargoItems", Tag.TAG_COMPOUND)) {
            CompoundTag item = (CompoundTag) entry;
            int slot = Byte.toUnsignedInt(item.getByte("Slot"));
            if (slot < storage.getContainerSize()) {
                storage.setItem(slot, MinecraftVersionCompat.readItem(item, level().registryAccess()));
            }
        }
    }

    @Override
    public void remove(RemovalReason reason) {
        if ((reason == RemovalReason.KILLED || reason == RemovalReason.DISCARDED)
                && level() instanceof ServerLevel && !isRemoved()) {
            Containers.dropContents(level(), this, storage);
        }
        super.remove(reason);
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar registrar) {
        registrar.add(new AnimationController<>(this, "winch", 0,
                state -> entityData.get(WINDING) ? state.setAndContinue(TURN) : PlayState.STOP));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return animationCache;
    }

    @Override
    public SiegeSoundProfile getSoundProfile() {
        return SOUNDS;
    }

    @Override
    public Vec3 getPlayerPOV() {
        return Vec3.ZERO;
    }

    @Override
    public void triggerAnimation(String animationName) {
    }

    @Override
    public void stopAnimation(String animationName) {
    }

    private static InteractionResult tell(Player player, String key) {
        player.displayClientMessage(Component.translatable("message.siegeworks.wagon." + key), true);
        return InteractionResult.SUCCESS;
    }
}
