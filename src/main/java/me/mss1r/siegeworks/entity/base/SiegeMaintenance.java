package me.mss1r.siegeworks.entity.base;

import me.mss1r.axiomata.blueprint.api.definition.BlueprintDefinition.Material;
import me.mss1r.siegeworks.config.SiegeworksServerConfig;
import me.mss1r.siegeworks.event.SiegeMaintenanceCheckEvent;
import me.mss1r.siegeworks.event.SiegeMaintenanceCompletedEvent;
import me.mss1r.siegeworks.event.SiegeMaintenanceEvents;
import me.mss1r.siegeworks.gameplay.deployment.SiegeDeploymentLimits;
import me.mss1r.siegeworks.gameplay.maintenance.SiegeMaintenanceData;
import me.mss1r.siegeworks.gameplay.ownership.SiegeAccess;
import me.mss1r.siegeworks.network.MaintenanceActionC2SPayload;
import me.mss1r.siegeworks.network.OpenMaintenanceS2CPayload;
import me.mss1r.siegeworks.network.SiegeworksNetworking;
import me.mss1r.siegeworks.platform.MinecraftVersionCompat;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.jetbrains.annotations.Nullable;

import java.util.List;

final class SiegeMaintenance {
    private static final String TAG_DISMANTLING = "Dismantling";
    private static final float WRECKAGE_SHARE = 0.25F;
    private static final String TAG_DISMANTLE_PROGRESS = "DismantleProgress";
    private static final int HIT_COOLDOWN_TICKS = 5;

    private final AbstractSiegeEntity siege;
    private int hitCooldown;

    SiegeMaintenance(AbstractSiegeEntity siege) {
        this.siege = siege;
    }

    void save(CompoundTag tag) {
        tag.putBoolean(TAG_DISMANTLING, siege.isDismantling());
        tag.putInt(TAG_DISMANTLE_PROGRESS, siege.getDismantleProgress());
    }

    void load(CompoundTag tag) {
        if (tag.contains(TAG_DISMANTLING)) {
            setDismantling(tag.getBoolean(TAG_DISMANTLING));
        }
        if (tag.contains(TAG_DISMANTLE_PROGRESS)) {
            setDismantleProgress(tag.getInt(TAG_DISMANTLE_PROGRESS));
        }
    }

    private void setDismantling(boolean dismantling) {
        siege.getEntityData().set(AbstractSiegeEntity.DISMANTLING, dismantling);
        if (!dismantling) {
            setDismantleProgress(0);
        }
    }

    private void setDismantleProgress(int progress) {
        siege.getEntityData().set(AbstractSiegeEntity.DISMANTLE_PROGRESS, Math.max(0, progress));
    }

    void dropWreckage() {
        // Axiomata already refunds unfinished builds.
        for (Material material : SiegeMaintenanceData.forSiege(siege).ingredients()) {
            int count = (int) Math.floor(material.count() * WRECKAGE_SHARE);
            if (count > 0) {
                siege.spawnAtLocation(material.returnStack().copyWithCount(count));
            }
        }
    }

    void tick() {
        if (hitCooldown > 0) {
            hitCooldown--;
        }
    }

    void openScreen(ServerPlayer player) {
        SiegeMaintenanceData.MaintenanceRecipe recipe = SiegeMaintenanceData.forSiege(siege);
        SiegeworksNetworking.sendToPlayer(player, new OpenMaintenanceS2CPayload(
                siege.getId(),
                siege.getName(),
                Mth.ceil(siege.getHealth()),
                Mth.ceil(siege.getMaxHealth()),
                !recipe.isEmpty(),
                siege.isDismantling(),
                siege.getDismantleProgress(),
                SiegeMaintenanceData.dismantleRequiredHits(siege),
                SiegeMaintenanceData.formatItems(SiegeMaintenanceData.repairCost(siege)),
                SiegeMaintenanceData.formatItems(SiegeMaintenanceData.dismantleRefund(siege)),
                siege.finish().flags(),
                siege.finish().waxApplied(),
                siege.finish().waxRequired(),
                siege.finish().copperApplied(),
                siege.finish().copperRequired(),
                (int) Math.round(SiegeworksServerConfig.getWeatheringHealthLoss() * 100.0D)
        ));
    }

    void handleAction(ServerPlayer player, int action) {
        if (!siege.isAlive() || !siege.isFullyBuilt() || player.distanceToSqr(siege) > 64.0D) {
            return;
        }

        switch (action) {
            case MaintenanceActionC2SPayload.ACTION_REPAIR -> {
                if (!canUseMenu(player, SiegeMaintenanceCheckEvent.Action.REPAIR)) return;
                repairFromMenu(player);
            }
            case MaintenanceActionC2SPayload.ACTION_START_DISMANTLE -> {
                if (!canUseMenu(player, SiegeMaintenanceCheckEvent.Action.START_DISMANTLE)) return;
                startDismantling(player);
            }
            case MaintenanceActionC2SPayload.ACTION_CANCEL_DISMANTLE -> {
                if (!canUseMenu(player, SiegeMaintenanceCheckEvent.Action.CANCEL_DISMANTLE)) return;
                cancelDismantling(player);
            }
            case MaintenanceActionC2SPayload.ACTION_REFRESH -> { }
            default -> { return; }
        }
        if (!siege.isRemoved()) openScreen(player);
    }

    private boolean canUseMenu(ServerPlayer player, SiegeMaintenanceCheckEvent.Action action) {
        var permission = action == SiegeMaintenanceCheckEvent.Action.REPAIR
                ? SiegeAccess.Action.REPAIR : SiegeAccess.Action.DISMANTLE;
        if (!SiegeAccess.allows(player, siege, permission)) {
            player.displayClientMessage(Component.translatable("message.siegeworks.access.denied"), true);
            return false;
        }
        return allowsMaintenance(player, action);
    }

    private boolean allowsMaintenance(ServerPlayer player, SiegeMaintenanceCheckEvent.Action action) {
        var event = new SiegeMaintenanceCheckEvent(player, siege, action);
        SiegeMaintenanceEvents.CHECK.invoker().check(event);
        return event.allowed();
    }

    void handleHammerHit(Player player, ServerLevel level) {
        performHit(player, level, null);
    }

    boolean needsRepair() {
        return siege.isOperational()
                && siege.getHealth() < siege.getMaxHealth()
                && !SiegeMaintenanceData.forSiege(siege).isEmpty();
    }

    boolean hasRepairMaterials(Container materials) {
        return needsRepair() && MaintenanceMaterials.has(materials, SiegeMaintenanceData.repairCost(siege));
    }

    boolean repairFromWorker(LivingEntity worker, Container materials) {
        if (!needsRepair() || !SiegeAccess.allows(worker, siege, SiegeAccess.Action.REPAIR)) {
            return false;
        }

        List<Material> cost = SiegeMaintenanceData.repairCost(siege);
        if (cost.isEmpty() || !MaintenanceMaterials.has(materials, cost)) {
            return false;
        }

        MaintenanceMaterials.consume(materials, cost);
        MinecraftVersionCompat.damageHeldItem(worker.getMainHandItem(), 1, worker, InteractionHand.MAIN_HAND);
        finishRepair(null);
        return true;
    }

    boolean canStartAutomatedDismantling(LivingEntity worker) {
        return siege.isOperational()
                && !SiegeMaintenanceData.forSiege(siege).isEmpty()
                && siege.getPassengers().stream().allMatch(passenger -> passenger == worker)
                && SiegeAccess.allows(worker, siege, SiegeAccess.Action.DISMANTLE);
    }

    boolean startAutomatedDismantling(LivingEntity worker) {
        if (!canStartAutomatedDismantling(worker)) {
            return false;
        }
        beginDismantling();
        return true;
    }

    void cancelAutomatedDismantling() {
        if (siege.isDismantling()) {
            setDismantling(false);
        }
    }

    boolean performAutomatedDismantleHit(LivingEntity worker, @Nullable Container refundTarget) {
        return siege.level() instanceof ServerLevel serverLevel
                && performHit(worker, serverLevel, refundTarget);
    }

    private void repairFromMenu(ServerPlayer player) {
        if (siege.isDismantling()) {
            player.displayClientMessage(Component.translatable("message.siegeworks.maintenance.cancel_first"), true);
            return;
        }
        if (siege.getHealth() >= siege.getMaxHealth()) {
            player.displayClientMessage(Component.translatable("message.siegeworks.maintenance.already_repaired"), true);
            return;
        }

        List<Material> cost = SiegeMaintenanceData.repairCost(siege);
        if (cost.isEmpty()) {
            player.displayClientMessage(Component.translatable("message.siegeworks.maintenance.no_recipe"), true);
            return;
        }
        if (!player.isCreative() && !MaintenanceMaterials.has(player, cost)) {
            player.displayClientMessage(Component.translatable("message.siegeworks.maintenance.not_enough"), true);
            return;
        }

        if (!player.isCreative()) {
            MaintenanceMaterials.consume(player, cost);
            MinecraftVersionCompat.damageHeldItem(player.getMainHandItem(), 1, player, InteractionHand.MAIN_HAND);
        }

        finishRepair(player);
    }

    private void finishRepair(@Nullable ServerPlayer player) {
        float restored = siege.getMaxHealth() - siege.getHealth();
        siege.setHealth(siege.getMaxHealth());
        siege.finish().onRepaired(restored);
        if (player != null) {
            SiegeMaintenanceEvents.COMPLETED.invoker().completed(new SiegeMaintenanceCompletedEvent(
                    player, siege, SiegeMaintenanceCompletedEvent.Action.REPAIR, Mth.ceil(restored)));
        }
        if (siege.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(ParticleTypes.ELECTRIC_SPARK,
                    siege.getX(), siege.getY() + siege.getBbHeight() * 0.5D, siege.getZ(),
                    12, 0.6D, 0.8D, 0.6D, 0.05D);
            siege.audio.playNearby(serverLevel, SoundEvents.ANVIL_USE, 18.0D, 0.5F);
        }
    }

    private void startDismantling(ServerPlayer player) {
        if (!siege.isOperational()) return;
        if (SiegeMaintenanceData.forSiege(siege).isEmpty()) {
            player.displayClientMessage(Component.translatable("message.siegeworks.maintenance.no_recipe"), true);
            return;
        }
        if (!siege.getPassengers().isEmpty()) {
            player.displayClientMessage(Component.translatable("message.siegeworks.maintenance.passengers"), true);
            return;
        }

        beginDismantling();
        player.displayClientMessage(Component.translatable("message.siegeworks.maintenance.dismantle_started"), true);
    }

    private void beginDismantling() {
        if (siege.loading.active()) siege.loading.cancelSession();
        siege.setDebugAutoDriving(false);
        setDismantling(true);
        setDismantleProgress(0);
        siege.setMovementInput(0.0F, 0.0F);
    }

    private void cancelDismantling(ServerPlayer player) {
        if (!siege.isDismantling()) {
            return;
        }
        setDismantling(false);
        player.displayClientMessage(Component.translatable("message.siegeworks.maintenance.dismantle_cancelled"), true);
    }

    private boolean performHit(LivingEntity worker, ServerLevel serverLevel, @Nullable Container refundTarget) {
        if (!siege.isDismantling() || hitCooldown > 0) {
            return false;
        }

        if (!SiegeAccess.allows(worker, siege, SiegeAccess.Action.DISMANTLE)) {
            return false;
        }
        if (worker instanceof ServerPlayer player
                && !allowsMaintenance(player, SiegeMaintenanceCheckEvent.Action.DISMANTLE_HIT)) {
            return false;
        }

        if (SiegeMaintenanceData.forSiege(siege).isEmpty()) {
            setDismantling(false);
            return false;
        }

        hitCooldown = HIT_COOLDOWN_TICKS;
        if (!(worker instanceof Player player) || !player.isCreative()) {
            MinecraftVersionCompat.damageHeldItem(worker.getMainHandItem(), 1, worker, InteractionHand.MAIN_HAND);
        }

        int progress = siege.getDismantleProgress() + 1;
        setDismantleProgress(progress);
        serverLevel.sendParticles(ParticleTypes.CRIT,
                siege.getX(), siege.getY() + siege.getBbHeight() * 0.5D, siege.getZ(),
                4, 0.4D, 0.5D, 0.4D, 0.05D);
        serverLevel.playSound(null, siege.blockPosition(), SoundEvents.ANVIL_PLACE,
                SoundSource.BLOCKS, 0.65F, 1.25F);

        if (progress >= SiegeMaintenanceData.dismantleRequiredHits(siege)) {
            completeDismantling(serverLevel, worker, refundTarget);
        }
        return true;
    }

    private void completeDismantling(ServerLevel serverLevel, LivingEntity worker,
                                     @Nullable Container refundTarget) {
        SiegeMaintenanceData.dismantleRefund(siege).forEach(material ->
                MaintenanceMaterials.returnOrDrop(siege, serverLevel, refundTarget, material));
        serverLevel.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE,
                siege.getX(), siege.getY() + siege.getBbHeight() * 0.5D, siege.getZ(),
                16, 0.8D, 0.8D, 0.8D, 0.02D);
        siege.audio.playNearby(serverLevel, SoundEvents.ANVIL_BREAK, 24.0D, 0.6F);
        if (worker instanceof ServerPlayer serverPlayer) {
            SiegeMaintenanceEvents.COMPLETED.invoker().completed(new SiegeMaintenanceCompletedEvent(
                    serverPlayer, siege, SiegeMaintenanceCompletedEvent.Action.DISMANTLE, 0));
        }
        SiegeDeploymentLimits.unregister(siege);
        siege.discard();
    }
}
