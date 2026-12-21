package me.mss1r.siegeworks.integration.recruits;

import com.talhanation.recruits.entities.AbstractRecruitEntity;
import com.talhanation.recruits.entities.BowmanEntity;
import com.talhanation.recruits.entities.CrossBowmanEntity;
import com.talhanation.recruits.entities.SiegeEngineerEntity;
import me.mss1r.siegeworks.gameplay.firearm.FirearmActions;
import me.mss1r.siegeworks.gameplay.firearm.FirearmLoad;
import me.mss1r.siegeworks.gameplay.firearm.FirearmStack;
import me.mss1r.siegeworks.item.FirearmItem;
import me.mss1r.siegeworks.item.PowderFlaskItem;
import me.mss1r.siegeworks.registry.SiegeworksItems;
import me.mss1r.siegeworks.platform.SiegePlatform;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;
import java.util.Objects;

/** Recruits choose targets and supplies; the shared firearm executor performs every operation. */
public final class RecruitsFirearmGoal extends Goal {
    public static final double MELEE_RANGE_SQR = 25;
    private static final String BORROWED_MATERIAL = "SiegeworksFirearmBorrow";
    private final AbstractRecruitEntity recruit;
    private BorrowedMaterial borrowed;
    private BlockPos aimedOrder;
    private int aimTicks;
    private long nextAttempt;

    public RecruitsFirearmGoal(AbstractRecruitEntity recruit) {
        this.recruit = recruit;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override public boolean canUse() {
        recoverBorrowedMaterial();
        if (!(recruit.getMainHandItem().getItem() instanceof FirearmItem gun)
                || !recruit.getShouldRanged() || recruit.getState() == 3
                || recruit.needsToGetFood() || recruit.getShouldMount() || recruit.getShouldBlock()
                || recruit.getShouldMovePos() || recruit.isPassenger() || recruit.isUnderWater()) return false;
        if (recruit.getShouldFollow() && recruit.getOwner() != null
                && recruit.distanceToSqr(recruit.getOwner()) > 300) return false;
        if (recruit.getShouldHoldPos() && recruit.getHoldPos() != null
                && recruit.position().distanceToSqr(recruit.getHoldPos()) > 4) return false;
        LivingEntity target = recruit.getTarget();
        if (target != null && target.isAlive() && recruit.distanceToSqr(target) < MELEE_RANGE_SQR) return false;
        if (recruit.isUsingItem()) return true;
        var load = FirearmStack.load(recruit.getMainHandItem());
        var operation = nextOperation(load, gun);
        if (operation == FirearmLoad.Operation.PREPARE || operation == FirearmLoad.Operation.POWDER) {
            return hasPowderSupply();
        }
        if (operation != null) return operation.usesFreeHand() || operation == FirearmLoad.Operation.RAM_STORED
                || hasSupply(stack -> FirearmActions.operation(load, gun, stack) == operation);
        return (orderedPoint() != null || target != null && target.isAlive() && recruit.canAttack(target))
                && (gun.wheellock() || hasSupply(stack -> stack.is(Items.FLINT_AND_STEEL)));
    }

    @Override public boolean canContinueToUse() { return canUse(); }
    @Override public boolean requiresUpdateEveryTick() { return true; }

    @Override public void stop() {
        FirearmActions.cancelActive(recruit);
        recruit.stopUsingItem();
        restoreMaterial();
        recruit.setAggressive(false);
        recruit.getNavigation().stop();
        aimedOrder = null;
        aimTicks = 0;
    }

    @Override public void tick() {
        ItemStack weapon = recruit.getMainHandItem();
        // Mob can tick a running goal before checking canContinueToUse again.
        if (!(weapon.getItem() instanceof FirearmItem gun)) {
            stop();
            return;
        }
        var load = FirearmStack.load(weapon);
        boolean ready = load.charge() == FirearmLoad.Charge.READY;
        BlockPos order = ready ? orderedPoint() : null;
        LivingEntity target = ready && order == null ? recruit.getTarget() : null;
        if (target != null && (!target.isAlive() || target.isSpectator() || !recruit.canAttack(target))) target = null;
        Vec3 aim = order == null ? null : Vec3.atCenterOf(order);
        if (target != null) aim = target.position().add(0, target.getBbHeight() * .6, 0);
        double range = gun.wheellock() ? 64 : 48;
        boolean canAim = aim != null
                && recruit.distanceToSqr(aim) <= range * range
                && (target == null || recruit.getSensing().hasLineOfSight(target)) && clearShot(aim, target, order);

        if (borrowed != null && !borrowed.intact()) {
            stop();
            return;
        }
        if (recruit.isUsingItem()) {
            String action = me.mss1r.siegeworks.platform.MinecraftVersionCompat.customData(weapon).getString("FirearmAction");
            if (action.equals("AIM") || action.equals("FIRE")) {
                if (ready && (!canAim || !Objects.equals(order, aimedOrder))) {
                    stop();
                    return;
                }
                if (canAim) aimAt(aim);
                if (action.equals("AIM") && ++aimTicks >= 20) FirearmActions.requestFire(recruit);
            }
            return;
        }

        restoreMaterial();
        recruit.setAggressive(false);
        if (recruit.level().getGameTime() < nextAttempt) return;

        FirearmLoad.Operation operation = nextOperation(load, gun);
        if (operation != null) {
            // This tick can run before the goal selector rechecks supplies after a shot.
            if (operation == FirearmLoad.Operation.PREPARE && !hasPowderSupply()) return;
            if (operation == FirearmLoad.Operation.POWDER && !hasSupply(PowderFlaskItem::available)) {
                var flask = findSupply(stack -> stack.getItem() instanceof PowderFlaskItem);
                var powder = findSupply(stack -> stack.is(SiegeworksItems.BLACK_POWDER.get()));
                PowderFlaskItem.refill(flask, powder);
                recruit.getInventory().setChanged();
            }
            if (operation.usesFreeHand() || operation == FirearmLoad.Operation.RAM_STORED || supply(stack -> FirearmActions.operation(load, gun, stack) == operation)) {
                recruit.getNavigation().stop();
                if (!FirearmActions.beginOperation(recruit, operation)) restoreMaterial();
            } else nextAttempt = recruit.level().getGameTime() + 20;
            return;
        }
        if (!canAim) {
            aimTicks = 0;
            if (target != null && !recruit.getShouldHoldPos()
                    && (!recruit.getShouldFollow() || recruit.getOwner() == null
                    || recruit.distanceToSqr(recruit.getOwner()) <= 100)) {
                recruit.getNavigation().moveTo(target, 1.0);
            }
            return;
        }
        if (!gun.wheellock() && !supply(stack -> stack.is(Items.FLINT_AND_STEEL))) {
            nextAttempt = recruit.level().getGameTime() + 20;
            return;
        }
        recruit.getNavigation().stop();
        aimAt(aim);
        aimedOrder = order == null ? null : order.immutable();
        aimTicks = 0;
        if (FirearmActions.beginOperation(recruit, null)) recruit.setAggressive(true);
        else restoreMaterial();
    }

    private boolean hasPowderSupply() {
        return hasSupply(PowderFlaskItem::available)
                || (hasSupply(stack -> stack.getItem() instanceof PowderFlaskItem)
                && hasSupply(stack -> stack.is(SiegeworksItems.BLACK_POWDER.get())));
    }

    private FirearmLoad.Operation nextOperation(FirearmLoad load, FirearmItem gun) {
        var lock = load.lockAction(gun.wheellock());
        if (lock != null) return lock;
        if (load.accepts(FirearmLoad.Operation.POWDER, gun.wheellock())) return FirearmLoad.Operation.POWDER;
        if (load.charge() == FirearmLoad.Charge.POWDER) return FirearmLoad.Operation.BALL;
        if (load.charge() == FirearmLoad.Charge.BALL) {
            return gun.wheellock() && FirearmStack.hasRod(recruit.getMainHandItem())
                    ? FirearmLoad.Operation.RAM_STORED : FirearmLoad.Operation.RAM;
        }
        if (load.accepts(FirearmLoad.Operation.WIND, gun.wheellock())) return FirearmLoad.Operation.WIND;
        return null;
    }

    // RTS already distributes the zone across recruits. Read each assigned point so hold fire
    // and new orders take effect during aiming, including the hand cannon's ignition delay.
    private BlockPos orderedPoint() {
        if (recruit instanceof CrossBowmanEntity crossbow && crossbow.getShouldStrategicFire()) return crossbow.getStrategicFirePos();
        if (recruit instanceof BowmanEntity bow && bow.getShouldStrategicFire()) return bow.StrategicFirePos();
        if (recruit instanceof SiegeEngineerEntity engineer && engineer.getShouldStrategicFire()) return engineer.getStrategicFirePos();
        return null;
    }

    private void aimAt(Vec3 aim) {
        Vec3 delta = aim.subtract(recruit.getEyePosition());
        float yaw = (float) (Mth.atan2(delta.z, delta.x) * Mth.RAD_TO_DEG) - 90;
        float pitch = (float) (-Mth.atan2(delta.y, Math.sqrt(delta.horizontalDistanceSqr())) * Mth.RAD_TO_DEG);
        recruit.setYRot(yaw);
        recruit.setYHeadRot(yaw);
        recruit.setXRot(pitch);
        recruit.getLookControl().setLookAt(aim.x, aim.y, aim.z);
    }

    private boolean clearShot(Vec3 end, LivingEntity target, BlockPos order) {
        Vec3 start = recruit.getEyePosition();

        var hit = recruit.level().clip(new ClipContext(start, end, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, recruit));
        if (hit.getType() != HitResult.Type.MISS && !hit.getBlockPos().equals(order)) return false;
        for (LivingEntity other : recruit.level().getEntitiesOfClass(LivingEntity.class,
                new AABB(start, end).inflate(.3), entity -> entity != recruit && entity != target && entity.isAlive())) {
            if ((!recruit.canAttack(other) || recruit.isAlliedTo(other))
                    && other.getBoundingBox().inflate(.1).clip(start, end).isPresent()) return false;
        }
        return true;
    }

    private boolean supply(java.util.function.Predicate<ItemStack> matches) {
        if (matches.test(recruit.getOffhandItem())) return true;
        var inventory = recruit.getInventory();
        for (int slot = recruit.getInventorySlotIndex(EquipmentSlot.MAINHAND) + 1; slot < inventory.getContainerSize(); slot++) {
            if (matches.test(inventory.getItem(slot))) return borrow(slot);
        }
        return false;
    }

    private boolean borrow(int slot) {
        var inventory = recruit.getInventory();
        ItemStack material = inventory.getItem(slot);
        borrowed = new BorrowedMaterial(slot, material, recruit.getOffhandItem());
        var saved = new net.minecraft.nbt.CompoundTag();
        saved.putInt("Slot", slot);
        saved.putString("Material", itemId(material));
        saved.putString("Displaced", itemId(borrowed.displaced));
        SiegePlatform.persistentData(recruit).put(BORROWED_MATERIAL, saved);
        inventory.setItem(slot, borrowed.displaced);
        recruit.setItemInHand(InteractionHand.OFF_HAND, material);
        return true;
    }

    private boolean hasSupply(java.util.function.Predicate<ItemStack> matches) {
        return !findSupply(matches).isEmpty();
    }

    private ItemStack findSupply(java.util.function.Predicate<ItemStack> matches) {
        if (matches.test(recruit.getOffhandItem())) return recruit.getOffhandItem();
        var inventory = recruit.getInventory();
        for (int slot = recruit.getInventorySlotIndex(EquipmentSlot.MAINHAND) + 1; slot < inventory.getContainerSize(); slot++) {
            var stack = inventory.getItem(slot);
            if (matches.test(stack)) return stack;
        }
        return ItemStack.EMPTY;
    }

    private void restoreMaterial() {
        if (borrowed == null) return;
        if (borrowed.intact()) {
            recruit.getInventory().setItem(borrowed.slot, recruit.getOffhandItem());
            recruit.setItemInHand(InteractionHand.OFF_HAND, borrowed.displaced);
        }
        borrowed = null;
        SiegePlatform.persistentData(recruit).remove(BORROWED_MATERIAL);
    }

    /** Unloading a chunk loses the goal's session, but both actual stacks remain in the saved inventory. */
    private void recoverBorrowedMaterial() {
        var data = SiegePlatform.persistentData(recruit);
        if (borrowed != null || !data.contains(BORROWED_MATERIAL)) return;
        var saved = data.getCompound(BORROWED_MATERIAL);
        int slot = saved.getInt("Slot");
        var inventory = recruit.getInventory();
        if (slot > recruit.getInventorySlotIndex(EquipmentSlot.MAINHAND) && slot < inventory.getContainerSize()
                && itemId(inventory.getItem(slot)).equals(saved.getString("Displaced"))
                && (recruit.getOffhandItem().isEmpty() || itemId(recruit.getOffhandItem()).equals(saved.getString("Material")))) {
            ItemStack displaced = inventory.getItem(slot);
            inventory.setItem(slot, recruit.getOffhandItem());
            recruit.setItemInHand(InteractionHand.OFF_HAND, displaced);
        }
        data.remove(BORROWED_MATERIAL);
        FirearmActions.cancel(recruit, recruit.getMainHandItem());
    }

    private static String itemId(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    private final class BorrowedMaterial {
        final int slot;
        final ItemStack material, displaced;
        BorrowedMaterial(int slot, ItemStack material, ItemStack displaced) {
            this.slot = slot;
            this.material = material;
            this.displaced = displaced;
        }
        boolean intact() {
            return same(recruit.getInventory().getItem(slot), displaced) && same(recruit.getOffhandItem(), material);
        }
        private static boolean same(ItemStack first, ItemStack second) {
            return first == second || first.isEmpty() && second.isEmpty();
        }
    }
}
