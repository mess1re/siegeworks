package me.mss1r.siegeworks.entity.siege;

import me.mss1r.axiomata.loading.AutomatedLoadingSession;
import me.mss1r.axiomata.loading.LoadingRequirement;
import me.mss1r.siegeworks.api.SiegeActionResult;
import me.mss1r.siegeworks.api.SiegeAmmunitionControl;
import me.mss1r.siegeworks.api.SiegeAmmunitionMode;
import me.mss1r.siegeworks.api.SiegeOperationState;
import me.mss1r.siegeworks.entity.base.AbstractSiegeEntity;
import me.mss1r.siegeworks.gameplay.ballistics.EnginePot;
import me.mss1r.siegeworks.item.PotFilling;
import me.mss1r.siegeworks.item.SiegeAmmo;
import me.mss1r.siegeworks.registry.SiegeworksItems;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

import java.util.Set;

public abstract class AbstractCatapultEntity extends AbstractSiegeEntity implements SiegeAmmunitionControl {
    private static final Set<SiegeAmmunitionMode> AUTOMATED_AMMUNITION_MODES = Set.of(
            SiegeAmmunitionMode.AUTO, SiegeAmmunitionMode.STANDARD, SiegeAmmunitionMode.INCENDIARY);
    private static final LoadingRequirement STONE = LoadingRequirement.consume(Items.STONE).timedBy("stone");
    private static final LoadingRequirement POT =
            LoadingRequirement.consume(SiegeworksItems.FIRE_PROJECTILE.get()).timedBy("fireProjectile");
    private static final LoadingRequirement GRAPESHOT =
            LoadingRequirement.consume(SiegeworksItems.GRAPESHOT.get()).timedBy("stone");

    private final AutomatedLoadingSession automatedLoading = new AutomatedLoadingSession();
    protected final EnginePot pot;

    protected AbstractCatapultEntity(EntityType<? extends LivingEntity> type, Level level,
                                     EntityDataAccessor<Integer> fuse) {
        super(type, level);
        pot = new EnginePot(this, fuse);
    }

    @Override
    public Set<SiegeAmmunitionMode> getSupportedAmmunitionModes() {
        return AUTOMATED_AMMUNITION_MODES;
    }

    protected boolean hasLaunchLoad() {
        return hasAmmoLoaded();
    }

    protected abstract void setShootAnimationTick(int tick);

    protected final void startShot(ServerLevel serverLevel, LivingEntity operator) {
        triggerAnimation("shoot");
        setShootAnimationTick(0);
        startRecovery();
        playShootSound(serverLevel);
        setOperator(operator);
    }

    protected final InteractionResult beginAmmoLoading(Player player, InteractionHand hand, ServerLevel serverLevel) {
        LoadingRequirement match = findMatchingAmmo(player.getItemInHand(hand));
        if (match == null) {
            showAmmoListMessage(player);
            return InteractionResult.FAIL;
        }
        if (!loading.canBegin(player, hand, match)) return InteractionResult.FAIL;
        return loading.begin(player, hand, serverLevel, 0, match);
    }

    @Override
    protected void completeLoadingAction(ServerLevel serverLevel, Player player, InteractionHand hand, int stageIndex) {
        ItemStack itemStack = player.getItemInHand(hand);
        PotFilling held = PotFilling.of(itemStack);
        LoadingRequirement match = findMatchingAmmo(itemStack);

        if (match == null || !itemStack.is(loading.activeItem())) {
            player.displayClientMessage(Component.translatable("siege.loading.cancelled"), true);
            return;
        }

        if (!loading.consume(player, hand, match)) return;

        if (SiegeAmmo.isStoneProjectile(match.item())) {
            setAmmoLoaded(SiegeAmmo.stoneAmmoKey(match.item()));
        } else if (match.item() == SiegeworksItems.GRAPESHOT.get()) {
            setAmmoLoaded(SiegeAmmo.AMMO_GRAPESHOT);
        } else {
            setAmmoLoaded(pot.load(held));
            if (!held.canLight()) {
                player.displayClientMessage(Component.translatable("siege.pot.loaded_unsealed"), true);
            }
        }
        setWindingTime(getLoadingRequirementTicks("winding"));
        setOperator(player);
    }

    protected final LoadingRequirement findMatchingAmmo(ItemStack stack) {
        if (SiegeAmmo.isStoneProjectile(stack)) {
            return LoadingRequirement.consume(stack.getItem()).timedBy("stone");
        }
        if (PotFilling.isPot(stack)) {
            return LoadingRequirement.consume(stack.getItem()).timedBy("fireProjectile");
        }
        if (stack.is(STONE.item())) return STONE;
        if (stack.is(POT.item())) return POT;
        if (stack.is(GRAPESHOT.item())) return GRAPESHOT;
        return null;
    }

    private void showAmmoListMessage(Player player) {
        Component ammoList = SiegeAmmo.stoneAmmoDescription()
                .copy().append(", ").append(GRAPESHOT.item().getDefaultInstance().getHoverName())
                .append(", ").append(POT.item().getDefaultInstance().getHoverName());
        player.displayClientMessage(Component.translatable("siege.loading.need_one_of", ammoList), true);
    }

    @Override
    public SiegeActionResult advancePrimaryAction(LivingEntity operator, Container inventory) {
        if (!(level() instanceof ServerLevel serverLevel) || !isOperator(operator)) {
            automatedLoading.reset();
            return SiegeActionResult.DENIED;
        }
        if (loading.active() || getCooldown() > 0 || !isWindingComplete()) {
            return SiegeActionResult.IN_PROGRESS;
        }
        if (hasLaunchLoad()) {
            if (!allowFire(operator)) return SiegeActionResult.DENIED;
            pot.lightByCrew();
            startShot(serverLevel, operator);
            notifyFired(operator);
            return SiegeActionResult.FIRED;
        }

        AutomatedAmmo ammo = findAutomatedAmmo(inventory);
        if (ammo == null || !AutomatedLoadingSession.hasRequiredItem(inventory, ammo.stage(), ammo.item())) {
            automatedLoading.reset();
            return SiegeActionResult.MISSING_AMMUNITION;
        }
        if (automatedLoading.needsStart(operator, 0)) {
            automatedLoading.start(operator, 0, getLoadingRequirementTicks(ammo.stage().timingKey()));
            onLoadingStart(serverLevel);
        }
        if (!automatedLoading.tickComplete()) {
            return SiegeActionResult.IN_PROGRESS;
        }
        String loaded = ammo.ammoKey();
        if (SiegeAmmo.isFireAmmoKey(loaded)) {
            PotFilling sealed = EnginePot.takeSealed(inventory);
            if (sealed == null) {
                automatedLoading.reset();
                return SiegeActionResult.MISSING_AMMUNITION;
            }
            loaded = pot.load(sealed);
        } else if (!AutomatedLoadingSession.finishStage(inventory, ammo.stage(), ammo.item(), operator)) {
            automatedLoading.reset();
            return SiegeActionResult.MISSING_AMMUNITION;
        }

        setAmmoLoaded(loaded);
        setWindingTime(getLoadingRequirementTicks("winding"));
        setOperator(operator);
        automatedLoading.reset();
        return SiegeActionResult.LOADED;
    }

    @Override
    public void cancelPrimaryAction(LivingEntity operator) {
        automatedLoading.cancel(operator);
    }

    @Override
    public SiegeOperationState getOperationState() {
        return automatedLoading.isActive() ? SiegeOperationState.LOADING : super.getOperationState();
    }

    private AutomatedAmmo findAutomatedAmmo(Container inventory) {
        SiegeAmmunitionMode mode = getAutomatedAmmunitionMode();
        if (mode == SiegeAmmunitionMode.INCENDIARY) {
            return findAutomatedFireAmmo(inventory);
        }
        AutomatedAmmo stoneAmmo = findAutomatedStoneAmmo(inventory);
        if (stoneAmmo != null || mode == SiegeAmmunitionMode.STANDARD) {
            return stoneAmmo;
        }
        return findAutomatedFireAmmo(inventory);
    }

    private AutomatedAmmo findAutomatedStoneAmmo(Container inventory) {
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            ItemStack stack = inventory.getItem(slot);
            if (SiegeAmmo.isStoneProjectile(stack)) {
                LoadingRequirement stage = LoadingRequirement.consume(stack.getItem()).timedBy("stone");
                return new AutomatedAmmo(stage, stack.getItem(), SiegeAmmo.stoneAmmoKey(stack.getItem()));
            }
            if (SiegeAmmo.isGrapeshot(stack)) {
                return new AutomatedAmmo(GRAPESHOT, stack.getItem(), SiegeAmmo.AMMO_GRAPESHOT);
            }
        }
        return null;
    }

    private AutomatedAmmo findAutomatedFireAmmo(Container inventory) {
        Item fireProjectile = SiegeworksItems.FIRE_PROJECTILE.get();
        if (EnginePot.hasSealed(inventory)) {
            return new AutomatedAmmo(POT, fireProjectile, SiegeAmmo.AMMO_FIRE);
        }
        return null;
    }

    @Override
    protected boolean shouldPlayLoadingSoundOnStart() {
        return false;
    }

    @Override
    protected boolean shouldLoopReloadSoundDuringVisualReload() {
        return true;
    }

    private record AutomatedAmmo(LoadingRequirement stage, Item item, String ammoKey) {
    }
}
