package me.mss1r.siegeworks.entity.base;

import me.mss1r.axiomata.loading.LoadingProgress;
import me.mss1r.axiomata.loading.LoadingRequirement;
import me.mss1r.siegeworks.gameplay.ownership.SiegeAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public final class SiegeLoading {
    private final AbstractSiegeEntity siege;
    private Player actor;
    private InteractionHand hand = InteractionHand.MAIN_HAND;
    private int stageIndex = -1;
    private int remainingTicks;
    private int totalTicks;
    private Item item = Items.AIR;
    private String status = "";
    private Item completingItem = Items.AIR;
    private int visualReloadSoundTicks;

    SiegeLoading(AbstractSiegeEntity siege) {
        this.siege = siege;
    }

    private static Component message(String key, Object... args) {
        return Component.translatable("siege.loading." + key, args);
    }

    public boolean active() {
        return stageIndex >= 0;
    }

    public Item activeItem() {
        return item == Items.AIR ? completingItem : item;
    }

    public void clear() {
        stageIndex = -1;
        remainingTicks = 0;
        totalTicks = 0;
        item = Items.AIR;
        status = "";
        actor = null;
        hand = InteractionHand.MAIN_HAND;
    }

    public void cancelIfStageChanged(int newStage) {
        if (active() && stageIndex != newStage) {
            cancelSession();
        }
    }

    public boolean continueIfHeldItemMatches(Player player) {
        if (!active()) {
            return false;
        }
        if (actor != null && actor.getUUID().equals(player.getUUID()) && !hasActiveItem(player)) {
            cancel(player, message("cancelled"));
            return false;
        }
        return true;
    }

    public InteractionResult begin(Player player, InteractionHand usedHand, ServerLevel level,
                                   int newStageIndex, LoadingRequirement stage) {
        return begin(player, usedHand, level, newStageIndex, stage, siege.getLoadingRequirementTicks(stage.timingKey()));
    }

    public InteractionResult begin(Player player, InteractionHand usedHand, ServerLevel level,
                                   int newStageIndex, LoadingRequirement stage, int durationTicks) {
        if (active()) {
            return showProgress(player);
        }

        ItemStack stack = player.getItemInHand(usedHand);
        stageIndex = newStageIndex;
        remainingTicks = Math.max(1, durationTicks);
        totalTicks = remainingTicks;
        item = stack.getItem();
        status = stage.feedback();
        actor = player;
        hand = usedHand;
        siege.onLoadingStart(level);
        if (siege.shouldPlayLoadingSoundOnStart()) {
            siege.playReloadSound(level);
        }
        showProgress(player);
        return InteractionResult.SUCCESS;
    }

    public InteractionResult beginMountedStage(Player player, InteractionHand usedHand,
                                               ServerLevel level, LoadingRequirement[] stages) {
        if (siege.getFirstPassenger() != player) {
            return InteractionResult.PASS;
        }
        if (active()) {
            return showProgress(player);
        }
        if (siege.getCooldown() > 0) {
            return showCooldown(player);
        }

        int currentStage = siege.getLoadStage();
        if (currentStage < 0 || currentStage >= stages.length) {
            return InteractionResult.SUCCESS;
        }

        LoadingRequirement stage = stages[currentStage];
        if (!canBegin(player, usedHand, stage)) {
            return InteractionResult.SUCCESS;
        }
        return begin(player, usedHand, level, currentStage, stage);
    }

    public boolean acceptsMountedItem(Player player, InteractionHand usedHand, LoadingRequirement[] stages) {
        if (siege.getFirstPassenger() != player) {
            return false;
        }

        ItemStack stack = player.getItemInHand(usedHand);
        if (active()) {
            return stack.is(activeItem());
        }

        int currentStage = siege.getLoadStage();
        return currentStage >= 0 && currentStage < stages.length
                && stages[currentStage].matches(stack.getItem());
    }

    public void tick(ServerLevel level) {
        if (!active()) {
            return;
        }

        Player activeActor = actor;
        if (activeActor == null || !activeActor.isAlive() || activeActor.isRemoved()
                || activeActor.level() != level) {
            cancelSession();
            return;
        }

        double serviceRange = siege.getReloadServiceRange();
        if (activeActor.distanceToSqr(siege) > serviceRange * serviceRange
                || siege.getLoadStage() != stageIndex || !hasActiveItem(activeActor)) {
            cancel(activeActor, message("cancelled"));
            return;
        }

        remainingTicks--;
        int elapsedTicks = totalTicks - remainingTicks;
        siege.onLoadingActionTick(level, activeActor, hand, elapsedTicks, totalTicks);

        if (remainingTicks > 0) {
            if (remainingTicks % 10 == 0) {
                showProgress(activeActor);
            }
            return;
        }

        if (!SiegeAccess.canOperate(activeActor, siege)) {
            cancel(activeActor, Component.translatable("message.siegeworks.access.denied"));
            return;
        }
        int completedStage = stageIndex;
        InteractionHand completedHand = hand;
        Item completedItem = item;
        clear();
        completingItem = completedItem;
        try {
            siege.completeLoadingAction(level, activeActor, completedHand, completedStage);
        } finally {
            completingItem = Items.AIR;
        }
    }

    public void tickVisualReloadSound(ServerLevel level) {
        if (!siege.shouldLoopReloadSoundDuringVisualReload() || active() || !siege.hasAmmoLoaded()
                || siege.getWindingTime() <= 0 || !siege.isAlive()) {
            visualReloadSoundTicks = 0;
            return;
        }

        if (visualReloadSoundTicks <= 0) {
            siege.playReloadSound(level);
            visualReloadSoundTicks = Math.max(1, siege.getVisualReloadSoundIntervalTicks());
            return;
        }

        visualReloadSoundTicks--;
    }

    public InteractionResult showProgress(Player player) {
        if (!active()) {
            return InteractionResult.SUCCESS;
        }

        if (actor != null && !player.getUUID().equals(actor.getUUID())) {
            player.displayClientMessage(message("busy"), true);
            return InteractionResult.SUCCESS;
        }

        player.displayClientMessage(status.isEmpty() ? message("state.ammunition",
                LoadingProgress.bar(totalTicks - remainingTicks, totalTicks)) : Component.translatable(status,
                LoadingProgress.bar(totalTicks - remainingTicks, totalTicks)), true);
        return InteractionResult.SUCCESS;
    }

    public InteractionResult showCooldown(Player player) {
        int remaining = siege.getCooldown();
        if (remaining <= 0) {
            return InteractionResult.SUCCESS;
        }

        int total = Math.max(siege.cooldownTotalTicks(), remaining);
        player.displayClientMessage(Component.translatable(siege.getCooldownStatusKey(),
                LoadingProgress.bar(total - remaining, total)), true);
        return InteractionResult.SUCCESS;
    }

    public InteractionResult showWinding(Player player) {
        int remaining = siege.getWindingTime();
        if (remaining <= 0) {
            return InteractionResult.SUCCESS;
        }

        int total = Math.max(siege.getWindingTotal(), remaining);
        player.displayClientMessage(message("state.winding",
                LoadingProgress.bar(total - remaining, total)), true);
        return InteractionResult.SUCCESS;
    }

    public boolean canBegin(Player player, InteractionHand usedHand, LoadingRequirement required) {
        ItemStack stack = player.getItemInHand(usedHand);

        if (!required.matches(stack.getItem())) {
            showRequiredItem(player, required);
            return false;
        }

        if (!player.isCreative() && stack.getCount() < required.requiredStackCount()) {
            showRequiredAmount(player, required);
            return false;
        }
        return true;
    }

    public boolean consume(Player player, InteractionHand usedHand, LoadingRequirement required) {
        ItemStack stack = player.getItemInHand(usedHand);
        if (!required.matches(stack.getItem())
                || (activeItem() != Items.AIR && !stack.is(activeItem()))) {
            showRequiredItem(player, required);
            return false;
        }

        if (!required.tryConsume(player, usedHand)) {
            showRequiredAmount(player, required);
            return false;
        }
        return true;
    }

    private void cancel(Player actor, Component reason) {
        cancelSession();
        actor.displayClientMessage(reason, true);
    }

    private boolean hasActiveItem(Player actor) {
        return item != Items.AIR && actor.getItemInHand(hand).is(item);
    }

    void cancelSession() {
        siege.onLoadingActionCancelled();
        clear();
    }

    private void showRequiredItem(Player player, LoadingRequirement required) {
        player.displayClientMessage(
                message("next", required.item().getDefaultInstance().getHoverName()),
                true);
    }

    private void showRequiredAmount(Player player, LoadingRequirement required) {
        player.displayClientMessage(
                message("need_amount", required.amount(),
                        required.item().getDefaultInstance().getHoverName()), true);
    }
}
