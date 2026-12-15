package me.mss1r.siegeworks.entity.base;

import java.util.UUID;
import me.mss1r.axiomata.ballistics.BallisticProjectile;
import me.mss1r.axiomata.ballistics.ImpactResolver;
import me.mss1r.axiomata.ballistics.profile.ImpactMaterialProfile;
import me.mss1r.axiomata.ballistics.profile.ProjectilePhysicsProfile;
import me.mss1r.axiomata.data.profile.ProfileCatalog;
import me.mss1r.siegeworks.api.SiegeEvents.Outcome;
import me.mss1r.siegeworks.api.SiegeEvents;
import me.mss1r.siegeworks.block.IncendiaryPotBlock;
import me.mss1r.siegeworks.data.profile.SiegeProfileCatalogs;
import me.mss1r.siegeworks.gameplay.ballistics.Ricochet;
import me.mss1r.siegeworks.gameplay.ballistics.SiegeBallisticsEnvironment;
import me.mss1r.siegeworks.gameplay.ballistics.SiegeBlockBreaker;
import me.mss1r.siegeworks.gameplay.damage.SiegeProjectileCombat;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

public abstract class SiegeProjectile extends BallisticProjectile {
    private UUID advancementShooter;

    @Override
    protected boolean canDeflect() { return getType().is(Ricochet.ENABLED); }

    @Override
    protected Vec3 deflection(ImpactMaterialProfile material, Vec3 normal) {
        var surface = Ricochet.surface(material);
        return surface == null ? Vec3.ZERO : surface.bounce(getDeltaMovement(), normal);
    }

    @Override
    protected void onDeflected(EntityHitResult hit, ImpactMaterialProfile material, Vec3 incoming, Vec3 outgoing) {
        var surface = Ricochet.surface(material);
        if (surface != null && level() instanceof ServerLevel server) {
            surface.play(server, hit.getLocation(), surface.soundType(), incoming.length());
            reportBounce(hit, incoming, outgoing);
        }
    }

    @Override
    protected void onHitBlock(BlockHitResult hit) {
        Vec3 incoming = getDeltaMovement();
        if (level() instanceof ServerLevel server && bounceOffBlock(server, hit)) return;
        resolveBlockHit(hit);
        reportImpact(hit, incoming);
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        Vec3 incoming = getDeltaMovement();
        resolveEntityHit(hit);
        if (!hasPendingRedirect()) reportImpact(hit, incoming);
    }

    protected void resolveBlockHit(BlockHitResult hit) { super.onHitBlock(hit); }
    protected void resolveEntityHit(EntityHitResult hit) { super.onHitEntity(hit); }
    protected boolean embeddedAfterHit() { return inGround; }

    private void reportImpact(HitResult hit, Vec3 incoming) {
        if (level().isClientSide) return;
        Outcome result = isRemoved() ? Outcome.STOPPED : embeddedAfterHit() ? Outcome.EMBEDDED : Outcome.PENETRATED;
        Vec3 outgoing = result == Outcome.PENETRATED ? getDeltaMovement() : Vec3.ZERO;
        SiegeEvents.PROJECTILE_IMPACT.invoker().accept(new SiegeEvents.ProjectileImpact(this, hit, result, incoming, outgoing));
    }

    private void reportBounce(HitResult hit, Vec3 incoming, Vec3 outgoing) {
        SiegeEvents.PROJECTILE_IMPACT.invoker().accept(
                new SiegeEvents.ProjectileImpact(this, hit, Outcome.RICOCHET, incoming, outgoing));
        SiegeEvents.RICOCHET.invoker().bounced(this, hit, incoming, outgoing);
    }

    private boolean bounceOffBlock(ServerLevel serverLevel, BlockHitResult blockHitResult) {
        if (canDeflect() && !blockHitResult.isInside()) {
            var pos = blockHitResult.getBlockPos();
            var state = serverLevel.getBlockState(pos);
            var surface = Ricochet.surface(serverLevel, pos, state);
            if (surface != null) {
                Vec3 incoming = getDeltaMovement();
                blockHitResult = Ricochet.exposedFace(serverLevel, state, blockHitResult, incoming);
                Vec3 normal = Vec3.atLowerCornerOf(blockHitResult.getDirection().getNormal());
                Vec3 outgoing = surface.bounce(incoming, normal);
                // A custom collision shape can stick out ahead of the block vanilla picked.
                if (outgoing != Vec3.ZERO && !redirectedThisTick()
                        && position().distanceToSqr(blockHitResult.getLocation()) > 1E-8
                        && sweepMissedEntityHit(serverLevel, position(), blockHitResult.getLocation(), incoming)) return true;
                if (redirectAt(blockHitResult, outgoing)) {
                    state.onProjectileHit(serverLevel, state, blockHitResult, this);
                    surface.play(serverLevel, blockHitResult.getLocation(), state.getSoundType(), incoming.length());
                    reportBounce(blockHitResult, incoming, outgoing);
                    return true;
                }
            }
        }
        return false;
    }

    public SiegeProjectile(EntityType<? extends SiegeProjectile> type, Level level) {
        super(type, level);
    }

    public SiegeProjectile(EntityType<? extends SiegeProjectile> type, LivingEntity shooter, Level level) {
        super(type, shooter, level);
    }

    @Override protected ProfileCatalog<ProjectilePhysicsProfile> profileCatalog() {
        return SiegeProfileCatalogs.PROJECTILES;
    }

    @Override protected ImpactResolver impacts() { return SiegeBallisticsEnvironment.IMPACTS; }
    @Override protected String blockAuthorityKey() { return "FiredBySiege"; }
    @Override protected boolean hasBlockAuthority(@Nullable Entity owner) { return owner instanceof AbstractSiegeEntity; }
    @Override protected UUID responsibleUuid(@Nullable Entity owner) { return SiegeBlockBreaker.responsibleUuid(owner); }
    @Override protected Player responsiblePlayer(@Nullable Entity owner) { return SiegeBlockBreaker.responsiblePlayer(owner); }
    @Override protected Player resolvePlayer(ServerLevel level, @Nullable UUID id) { return SiegeBlockBreaker.playerFor(level, id); }
    @Override protected boolean mayHitTarget(Entity target) { return SiegeProjectileCombat.mayHit(this, target); }
    @Override protected boolean mayHitFrom(@Nullable Entity machine, @Nullable Entity attacker, Entity target) {
        return SiegeProjectileCombat.mayHit(machine, attacker, target);
    }
    @Override protected Entity impactAttacker() { return SiegeProjectileCombat.responsibleAttacker(this); }
    @Override protected void onPayloadBurst(ServerLevel level, Vec3 position,
                                             ProjectilePhysicsProfile physics, @Nullable UUID responsible) {
        IncendiaryPotBlock.detonateAround(level, position, payloadFire(physics).radius(), responsible);
    }

    @Override public void setOwner(@Nullable Entity owner) {
        super.setOwner(owner);
        if (owner instanceof AbstractSiegeEntity engine) setReferenceSpeed(getPhysicsProfile().directHit().referenceSpeed().orElse(engine.getLaunchSpeed() * 20));
    }

    public boolean isFiredBySiege() { return canDamageBlocks(); }

    public void creditShotTo(@Nullable Entity operator) {
        advancementShooter = operator instanceof ServerPlayer player ? player.getUUID() : null;
    }

    @Nullable
    protected ServerPlayer creditedShooter(ServerLevel level) {
        return advancementShooter == null ? null : level.getServer().getPlayerList().getPlayer(advancementShooter);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (advancementShooter != null) tag.putUUID("AdvancementShooter", advancementShooter);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        advancementShooter = tag.hasUUID("AdvancementShooter") ? tag.getUUID("AdvancementShooter") : null;
    }
}
