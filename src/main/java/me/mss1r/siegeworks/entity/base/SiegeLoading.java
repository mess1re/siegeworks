package me.mss1r.siegeworks.entity.base;

import me.mss1r.axiomata.loading.LoadingController;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;

record SiegeLoading(AbstractSiegeEntity siege) implements LoadingController.Host {
    @Override public AbstractSiegeEntity entity() { return siege; }
    @Override public int loadStage() { return siege.getLoadStage(); }
    @Override public int cooldown() { return siege.getCooldown(); }
    @Override public boolean ammoLoaded() { return siege.hasAmmoLoaded(); }
    @Override public int windingTime() { return siege.getWindingTime(); }
    @Override public int windingTotal() { return siege.getWindingTotal(); }

    @Override
    public Component message(String key, Object... arguments) {
        return Component.translatable("siege.loading." + key, arguments);
    }

    @Override
    public int stageDuration(String configKey) {
        return siege.getLoadingRequirementTicks(configKey);
    }

    @Override
    public void loadingStarted(ServerLevel level) {
        siege.onLoadingStart(level);
    }

    @Override
    public void loadingTick(ServerLevel level, Player player, InteractionHand hand,
                            int elapsedTicks, int totalTicks) {
        siege.onLoadingActionTick(level, player, hand, elapsedTicks, totalTicks);
    }

    @Override
    public void loadingCompleted(ServerLevel level, Player player, InteractionHand hand, int stageIndex) {
        siege.completeLoadingAction(level, player, hand, stageIndex);
    }

    @Override
    public void loadingCancelled() {
        siege.onLoadingActionCancelled();
    }

    @Override
    public boolean playSoundOnStart() {
        return siege.shouldPlayLoadingSoundOnStart();
    }

    @Override
    public boolean loopVisualReloadSound() {
        return siege.shouldLoopReloadSoundDuringVisualReload();
    }

    @Override
    public int visualReloadSoundInterval() {
        return siege.getVisualReloadSoundIntervalTicks();
    }

    @Override
    public void playReloadSound(ServerLevel level) {
        siege.playReloadSound(level);
    }

    @Override
    public double serviceRange() {
        return siege.getReloadServiceRange();
    }

    @Override
    public int cooldownTotalTicks() {
        return siege.cooldownTotalTicks();
    }

    @Override
    public String cooldownStatusKey() {
        return siege.getCooldownStatusKey();
    }
}
