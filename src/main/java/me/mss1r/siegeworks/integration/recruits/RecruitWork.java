package me.mss1r.siegeworks.integration.recruits;

import com.talhanation.recruits.entities.AbstractRecruitEntity;
import com.talhanation.recruits.entities.SiegeEngineerEntity;
import me.mss1r.axiomata.blueprint.api.BlueprintTags;
import me.mss1r.siegeworks.entity.base.AbstractSiegeEntity;
import me.mss1r.siegeworks.platform.SiegePlatform;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Predicate;

final class RecruitWork {
    private static final String PREVIOUS_FOLLOW_STATE_TAG = "SiegeworksPreviousFollowState";
    private static final int TASK_FOLLOW_STATE = 6;
    private static final int HOLD_POSITION = 2;

    private RecruitWork() {
    }

    static boolean busy(AbstractRecruitEntity recruit) {
        return LadderTransportTask.hasTask(recruit)
                || recruit instanceof SiegeEngineerEntity engineer
                && (ConstructionTask.hasTask(engineer) || MaintenanceTask.hasTask(engineer));
    }

    static boolean cancel(AbstractRecruitEntity recruit) {
        boolean cancelled = LadderTransportTask.cancelTask(recruit);
        if (recruit instanceof SiegeEngineerEntity engineer) {
            // Old saves can have two assignments on one engineer.
            cancelled |= MaintenanceTask.cancelTask(engineer);
            cancelled |= ConstructionTask.cancelTask(engineer);
        }
        return cancelled;
    }

    static void beginTask(AbstractRecruitEntity recruit) {
        if (recruit instanceof SiegeEngineerEntity engineer && engineer.siegeController != null) {
            engineer.siegeController.reset();
            engineer.siegeController = null;
        }
        if (recruit.isPassenger()) {
            recruit.stopRiding();
            recruit.dismount = 180;
        }
        recruit.shouldMount(false, null);
        recruit.setTarget(null);
        RecruitsWalkOrders.stop(recruit);

        CompoundTag data = SiegePlatform.persistentData(recruit);
        if (!data.contains(PREVIOUS_FOLLOW_STATE_TAG) && recruit.getFollowState() != TASK_FOLLOW_STATE) {
            data.putInt(PREVIOUS_FOLLOW_STATE_TAG, recruit.getFollowState());
        }
        recruit.setFollowState(TASK_FOLLOW_STATE);
    }

    static void endTask(AbstractRecruitEntity recruit) {
        if (busy(recruit)) {
            return;
        }
        RecruitsWalkOrders.stop(recruit);
        CompoundTag data = SiegePlatform.persistentData(recruit);
        int previous = data.contains(PREVIOUS_FOLLOW_STATE_TAG)
                ? data.getInt(PREVIOUS_FOLLOW_STATE_TAG)
                : HOLD_POSITION;
        data.remove(PREVIOUS_FOLLOW_STATE_TAG);
        recruit.setFollowState(previous);
    }

    // Keep a candidate without a hammer so the menu can distinguish a missing hammer from a missing engineer.
    @Nullable
    static SiegeEngineerEntity findEngineer(List<AbstractRecruitEntity> recruits, Predicate<AbstractRecruitEntity> chosen,
                                             Vec3 target, @Nullable AbstractSiegeEntity machine) {
        SiegeEngineerEntity fallback = null;
        SiegeEngineerEntity nearest = null;
        double bestDistance = Double.POSITIVE_INFINITY;
        for (AbstractRecruitEntity recruit : recruits) {
            if (!(recruit instanceof SiegeEngineerEntity engineer) || !chosen.test(engineer)
                    || (engineer.isPassenger() && engineer.getVehicle() != machine) || busy(engineer)) {
                continue;
            }
            fallback = engineer;
            if (hammerSlot(engineer) < 0) continue;
            if (engineer.isPassenger()) return engineer;
            double distance = engineer.distanceToSqr(target);
            if (distance < bestDistance) {
                nearest = engineer;
                bestDistance = distance;
            }
        }
        return nearest == null ? fallback : nearest;
    }

    static int hammerSlot(SiegeEngineerEntity engineer) {
        Container inventory = engineer.getInventory();
        for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
            if (inventory.getItem(slot).is(BlueprintTags.CONSTRUCTION_HAMMERS)) return slot;
        }
        return -1;
    }

    static boolean equipHammer(SiegeEngineerEntity engineer) {
        if (engineer.getMainHandItem().is(BlueprintTags.CONSTRUCTION_HAMMERS)) return true;
        int slot = hammerSlot(engineer);
        if (slot < 0) return false;

        Container inventory = engineer.getInventory();
        int hand = engineer.getInventorySlotIndex(EquipmentSlot.MAINHAND);
        ItemStack hammer = inventory.getItem(slot);
        inventory.setItem(slot, inventory.getItem(hand));
        inventory.setItem(hand, hammer);
        engineer.setItemInHand(InteractionHand.MAIN_HAND, hammer);
        inventory.setChanged();
        return true;
    }
}
