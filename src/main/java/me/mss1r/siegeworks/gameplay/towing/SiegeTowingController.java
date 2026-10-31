package me.mss1r.siegeworks.gameplay.towing;

import me.mss1r.siegeworks.Siegeworks;
import me.mss1r.siegeworks.entity.base.AbstractSiegeEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Saddleable;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.minecraft.nbt.CompoundTag;
import java.util.UUID;
import me.mss1r.siegeworks.gameplay.crew.SiegePassengerPhysics;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class SiegeTowingController {
    private static final Set<String> WARNED_ABOUT_SETTINGS = ConcurrentHashMap.newKeySet();
    /** Max distance from the lead animal to take the reins. */
    private static final double REINS_REACH = 2.0D;

    private final AbstractSiegeEntity siege;
    private AbstractHorse linkedMount;
    private boolean migrateLegacy;
    private Vec3 lastHorsePosition;
    private Vec3 lastHorseTravel = Vec3.ZERO;
    private Entity motionOwner;
    private net.minecraft.core.BlockPos lastHorseBlock;
    private int missingMountTicks;
    private DraftHarnessGeometry clearanceGeometry;
    private float clearanceScale;
    private float maximumJointAngle;

    public float maximumJointAngle(AbstractHorse horse) {
        var geometry = DraftHarnessGeometry.forMount(horse);
        float scale = DraftHarnessGeometry.scale(horse);
        if (clearanceGeometry != geometry || clearanceScale != scale) {
            clearanceGeometry = geometry;
            clearanceScale = scale;
            maximumJointAngle = (float)geometry.maximumYaw(siege.towingProfile(), scale);
        }
        return maximumJointAngle;
    }

    public boolean articulated() { return siege.articulatedMountUuid() != null; }
    public boolean locallyPredicted() {
        AbstractHorse horse = primaryMount();
        return articulated() && siege.level().isClientSide && horse != null
                && horse.getControllingPassenger() instanceof Player player && player.isLocalPlayer();
    }
    public Vec3 lastHorsePosition() { return lastHorsePosition; }
    public Vec3 lastHorseTravel() { return lastHorseTravel; }
    private void resetMotionHistory(Vec3 position) {
        lastHorsePosition = position;
        lastHorseTravel = Vec3.ZERO;
        motionOwner = null;
    }
    public void beginHorseTick(AbstractHorse horse) {
        Entity owner = horse.getControllingPassenger();
        if (owner == null) owner = horse;
        if (motionOwner != owner) {
            resetMotionHistory(horse.position());
            motionOwner = owner;
        }
    }
    public void acceptHorsePosition(Vec3 position) {
        lastHorseTravel = lastHorsePosition == null ? Vec3.ZERO : position.subtract(lastHorsePosition);
        lastHorsePosition = position;
    }

    public static AbstractSiegeEntity engineFor(AbstractHorse horse) {
        if (horse.getVehicle() instanceof AbstractSiegeEntity legacy) return legacy;
        return horse instanceof DraftTowAttachment link ? link.siegeworks$towedEngine() : null;
    }

    public void save(CompoundTag tag) {
        if (articulated()) {
            tag.putUUID("ArticulatedDraftMount", siege.articulatedMountUuid());
            if (lastHorseBlock != null) tag.putLong("ArticulatedDraftPosition", lastHorseBlock.asLong());
        }
    }

    public void load(CompoundTag tag) {
        linkedMount = null;
        resetMotionHistory(null);
        lastHorseBlock = tag.contains("ArticulatedDraftPosition")
                ? net.minecraft.core.BlockPos.of(tag.getLong("ArticulatedDraftPosition")) : null;
        missingMountTicks = 0;
        siege.syncArticulatedMount(tag.hasUUID("ArticulatedDraftMount") ? tag.getUUID("ArticulatedDraftMount") : null, -1);
        migrateLegacy = !articulated() && siege.towingProfile() != null && siege.towingProfile().articulated();
    }

    public void tick() {
        if (!siege.level().isClientSide && migrateLegacy) {
            migrateLegacy = false;
            AbstractHorse old = primaryMount();
            if (old != null) attachMount(old);
        }
        if (!articulated()) return;
        AbstractHorse horse = primaryMount();
        if (horse != null && !siege.level().isClientSide) {
            missingMountTicks = 0;
            lastHorseBlock = horse.blockPosition();
            siege.syncArticulatedMount(horse.getUUID(), horse.getId());
            ((DraftTowAttachment) horse).siegeworks$setTowAttachment(siege);
        } else if (linkedMount != null && !linkedMount.isAlive() && !siege.level().isClientSide
                && (linkedMount.getRemovalReason() == null || linkedMount.getRemovalReason().shouldDestroy())) {
            detachMount();
        } else if (horse == null && !siege.level().isClientSide && ++missingMountTicks > 100
                && lastHorseBlock != null && siege.level().hasChunkAt(lastHorseBlock)) {
            detachMount();
        }
    }

    public boolean attachMount(AbstractHorse horse) {
        TowingProfile profile = siege.towingProfile();
        if (profile == null || !profile.articulated()) return horse.startRiding(siege, true);
        if (siege.level().isClientSide || articulated() || !siege.isFullyBuilt()
                || siege.getPassengers().stream().anyMatch(e -> e != horse)
                || !(horse instanceof DraftTowAttachment link) || link.siegeworks$hasTowAttachment()) return false;
        Vec3 seat = siege.position().add(SiegePassengerPhysics.rotatedSeatOffset(siege, horse));
        Vec3 feet = SiegePassengerPhysics.mountFooting(siege, horse, seat);
        if (!horse.level().noCollision(horse, horse.getBoundingBox().move(feet.subtract(horse.position())))) return false;
        siege.syncArticulatedMount(horse.getUUID(), horse.getId());
        linkedMount = horse;
        horse.stopRiding();
        link.siegeworks$setTowAttachment(siege);
        horse.setPos(feet);
        horse.setDeltaMovement(Vec3.ZERO);
        horse.setYRot(siege.getYRot()); horse.yRotO = siege.getYRot();
        horse.yBodyRot = horse.yBodyRotO = horse.yHeadRot = horse.yHeadRotO = siege.getYRot();
        resetMotionHistory(horse.position());
        lastHorseBlock = horse.blockPosition();
        missingMountTicks = 0;
        return true;
    }

    public void detachMount() {
        AbstractHorse horse = primaryMount();
        if (horse instanceof DraftTowAttachment link) link.siegeworks$setTowAttachment(null);
        siege.syncArticulatedMount(null, -1);
        linkedMount = null;
        resetMotionHistory(null);
        siege.setCurrentDriveSpeed(0);
    }

    public void removed(Entity.RemovalReason reason) {
        if (!siege.level().isClientSide && articulated()
                && (reason.shouldDestroy() || reason == Entity.RemovalReason.CHANGED_DIMENSION)) detachMount();
    }

    public SiegeTowingController(AbstractSiegeEntity siege) {
        this.siege = siege;
    }

    public static boolean isDraftMount(Entity entity) {
        return entity instanceof AbstractHorse;
    }

    @Nullable
    public AbstractHorse primaryMount() {
        if (articulated()) {
            if (linkedMount != null && linkedMount.isAlive() && linkedMount.level() == siege.level()
                    && linkedMount.getUUID().equals(siege.articulatedMountUuid())) return linkedMount;
            Entity resolved = siege.level() instanceof ServerLevel server
                    ? server.getEntity(siege.articulatedMountUuid()) : siege.level().getEntity(siege.articulatedMountId());
            if (resolved instanceof AbstractHorse horse && horse.isAlive() && horse.getUUID().equals(siege.articulatedMountUuid())) {
                linkedMount = horse;
                if (lastHorsePosition == null) lastHorsePosition = horse.position();
                return horse;
            }
            return null;
        }
        for (Entity passenger : siege.getPassengers()) {
            if (passenger instanceof AbstractHorse mount) {
                return mount;
            }
        }
        return null;
    }

    public List<AbstractHorse> mounts() {
        if (articulated()) {
            AbstractHorse mount = primaryMount();
            return mount == null ? List.of() : List.of(mount);
        }
        return siege.getPassengers().stream()
                .filter(AbstractHorse.class::isInstance)
                .map(AbstractHorse.class::cast)
                .toList();
    }

    public int mountSlot(Entity entity) {
        return isDraftMount(entity) ? mounts().indexOf(entity) : -1;
    }

    public boolean towed() {
        return articulated() || primaryMount() != null;
    }

    public boolean towable() {
        return siege.isFullyBuilt() && siege.towingProfile() != null;
    }

    public float modelTurnDegrees() {
        TowingProfile profile = siege.towingProfile();
        return profile == null ? 0.0F : profile.modelTurnDegrees();
    }

    public Vec3 defaultPivotOffset() {
        TowingProfile profile = siege.towingProfile();
        return profile == null || !towed() ? Vec3.ZERO : profile.pivotOffset();
    }

    public Vec3 pivotWorldOffset() {
        Vec3 pivot = siege.getTowPivotOffset();
        if (pivot.lengthSqr() == 0.0D) {
            return Vec3.ZERO;
        }
        float radians = (float) Math.toRadians(siege.getVisualRotationYInDegrees());
        double sin = Math.sin(radians);
        double cos = Math.cos(radians);
        return new Vec3(cos * pivot.x + sin * pivot.z, 0.0D, sin * pivot.x - cos * pivot.z);
    }

    @Nullable
    public Vec3 mountOffset(Entity entity) {
        TowingProfile profile = siege.towingProfile();
        if (profile == null || !isDraftMount(entity)) {
            return null;
        }
        int slot = mountSlot(entity);
        if (slot >= 0 && slot < profile.mountSlots().size()) {
            return profile.mountSlots().get(slot).mountOffset();
        }
        return profile.mountOffset();
    }

    public boolean canAddDraftMount(Entity entity) {
        if (!isDraftMount(entity)) {
            return false;
        }
        TowingProfile profile = siege.towingProfile();
        return profile != null && !articulated()
                && siege.getPassengers().stream().allMatch(SiegeTowingController::isDraftMount)
                && mounts().size() < profile.mountSlots().size();
    }

    public boolean operatorSlotAvailable() {
        return !towed();
    }

    /**
     * Mount whose rider holds the reins: the first one ridden by a player, else the first ridden at all. Other riders
     * just pull along, so it doesn't matter which mount a player sits on.
     */
    @Nullable
    public AbstractHorse drivingMount() {
        AbstractHorse ridden = null;
        for (AbstractHorse mount : mounts()) {
            Entity rider = mount.getFirstPassenger();
            if (rider instanceof Player) {
                return mount;
            }
            if (ridden == null && rider instanceof LivingEntity) {
                ridden = mount;
            }
        }
        return ridden;
    }

    public boolean isDrivenDraftMount(Entity passenger) {
        return passenger != null && passenger == drivingMount();
    }

    public boolean isPlayerControlledDraftMount(Entity passenger) {
        return isDrivenDraftMount(passenger) && passenger.getFirstPassenger() instanceof Player;
    }

    @Nullable
    public LivingEntity reinsHolder() {
        AbstractHorse driving = drivingMount();
        return driving != null && driving.getFirstPassenger() instanceof LivingEntity rider ? rider : null;
    }

    public InteractionResult interact(Player player, InteractionHand hand, ServerLevel level) {
        ItemStack heldStack = player.getItemInHand(hand);
        AbstractHorse primaryMount = primaryMount();

        if (heldStack.is(Items.LEAD)) {
            Optional<Mob> waitingMount = findNearestLeashedMount(player, level);
            if (waitingMount.isPresent()) {
                return attach(player, waitingMount.get());
            }
            if (primaryMount != null) {
                return detachToPlayer(player, primaryMount);
            }
            return towable() ? InteractionResult.SUCCESS : null;
        }

        if (primaryMount != null) {
            if (heldStack.is(Items.SHEARS)) {
                return detachWithDroppedLead(player, primaryMount);
            }
            // Reins are taken at the animal, not from anywhere on the engine.
            if (!primaryMount.getBoundingBox().inflate(REINS_REACH).contains(player.position())) {
                return null;
            }
            player.startRiding(primaryMount);
            return InteractionResult.SUCCESS;
        }
        return null;
    }

    public double[] dismountOffset(Entity passenger) {
        float yawRadians = (float) Math.toRadians(siege.getPassengerVisualYaw(passenger));
        double forwardX = -Math.sin(yawRadians);
        double forwardZ = Math.cos(yawRadians);
        double rightX = Math.cos(yawRadians);
        double rightZ = Math.sin(yawRadians);

        Vec3 offset = siege.getPassengerOffset(passenger);
        double offsetX = rightX * offset.x - forwardX * offset.z;
        double offsetZ = rightZ * offset.x - forwardZ * offset.z;
        return new double[]{offsetX, offsetZ};
    }

    public float collisionYaw(float yaw) {
        TowingProfile profile = siege.towingProfile();
        return !towed() || profile == null ? yaw : yaw + profile.modelTurnDegrees();
    }

    private Optional<Mob> findNearestLeashedMount(Player player, ServerLevel level) {
        return level.getEntitiesOfClass(Mob.class, siege.getBoundingBox().inflate(7.0),
                        mob -> canAddDraftMount(mob)
                                && mob.getLeashHolder() == player
                                && canAttach(mob)
                                && mob.distanceToSqr(player) <= 100.0)
                .stream()
                .min(Comparator.comparingDouble(siege::distanceToSqr));
    }

    private InteractionResult attach(Player player, Mob mob) {
        mob.dropLeash(true, false);
        mob.stopRiding();
        if (!(mob instanceof AbstractHorse horse) || !attachMount(horse)) {
            mob.setLeashedTo(player, true);
            return InteractionResult.FAIL;
        }

        warnAboutUnusableSettings(mob);
        siege.stopAnimation("set_up");
        siege.triggerAnimation("pick_up");
        player.playNotifySound(SoundEvents.LEASH_KNOT_PLACE, SoundSource.NEUTRAL, 1.0F, 1.0F);
        return InteractionResult.SUCCESS;
    }

    private void warnAboutUnusableSettings(Entity mount) {
        double speed = siege.getVelocity(mount);
        double turn = siege.getSteeringSpeedDegrees(mount);
        if (speed > 0.0D && turn > 0.0D) {
            return;
        }

        String id = BuiltInRegistries.ENTITY_TYPE.getKey(siege.getType()).getPath();
        if (WARNED_ABOUT_SETTINGS.add(id)) {
            Siegeworks.LOG.warn("{} can be hitched but will not be drawn: horseSpeed={} and"
                            + " horseTurnDegreesPerTick={} in the server config. A zero in either stops it.",
                    id, speed, turn);
        }
    }

    private InteractionResult detachToPlayer(Player player, Mob mob) {
        moveOffSiege(mob);
        mob.setLeashedTo(player, true);
        player.playNotifySound(SoundEvents.LEASH_KNOT_PLACE, SoundSource.NEUTRAL, 1.0F, 1.0F);
        return InteractionResult.SUCCESS;
    }

    private InteractionResult detachWithDroppedLead(Player player, Mob mob) {
        double[] offset = moveOffSiege(mob);
        ItemEntity leadEntity = new ItemEntity(siege.level(),
                siege.getX() + offset[0], siege.getY() + 0.5D, siege.getZ() + offset[1],
                new ItemStack(Items.LEAD));
        siege.level().addFreshEntity(leadEntity);
        player.playNotifySound(SoundEvents.SHEEP_SHEAR, SoundSource.NEUTRAL, 1.0F, 1.0F);
        return InteractionResult.SUCCESS;
    }

    private double[] moveOffSiege(Mob mob) {
        if (articulated() && mob == primaryMount()) {
            double[] offset = {mob.getX() - siege.getX(), mob.getZ() - siege.getZ()};
            detachMount();
            return offset;
        }
        mob.stopRiding();
        double[] offset = dismountOffset(mob);
        mob.setPos(siege.getX() + offset[0], siege.getY() + 0.5D, siege.getZ() + offset[1]);
        return offset;
    }

    private static boolean canAttach(Mob mob) {
        if (mob instanceof TamableAnimal tameable && !tameable.isTame()) {
            return false;
        }
        return !(mob instanceof Saddleable saddleable) || saddleable.isSaddled();
    }
}
