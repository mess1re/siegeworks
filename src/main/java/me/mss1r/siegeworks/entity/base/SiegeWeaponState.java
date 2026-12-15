package me.mss1r.siegeworks.entity.base;

import me.mss1r.siegeworks.api.SiegeAmmunitionMode;
import me.mss1r.siegeworks.api.SiegeOperationState;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.util.Mth;

final class SiegeWeaponState {
    static final float MINIMUM_SHOT_POWER = 0.20F;
    static final float MAXIMUM_SHOT_POWER = 1.10F;
    static final float SHOT_POWER_STEP = 0.10F;

    private static final String TAG_COOLDOWN = "Cooldown";
    private static final String TAG_COOLDOWN_TOTAL = "CooldownTotal";
    private static final String TAG_LOAD_STAGE = "LoadStage";
    private static final String TAG_AMMO_LOADED = "AmmoLoaded";
    private static final String TAG_SCATTERSHOT_COUNT = "ScattershotCount";
    private static final String TAG_AUTOMATED_AMMUNITION_MODE = "AutomatedAmmunitionMode";
    private static final String TAG_WINDING_TIME = "WindingTime";
    private static final String TAG_WINDING_TOTAL = "WindingTotal";
    private static final String TAG_SHOT_POWER = "ShotPower";
    private static final String TAG_ATTACK_HAPPENED = "AttackHappened";

    private final SynchedEntityData data;
    private int cooldownTotalTicks;

    SiegeWeaponState(SynchedEntityData data) {
        this.data = data;
    }

    void save(CompoundTag tag) {
        tag.putInt(TAG_COOLDOWN, cooldown());
        tag.putInt(TAG_COOLDOWN_TOTAL, cooldownTotalTicks);
        tag.putInt(TAG_LOAD_STAGE, loadStage());
        tag.putString(TAG_AMMO_LOADED, ammunition());
        tag.putInt(TAG_SCATTERSHOT_COUNT, scattershotCount());
        tag.putString(TAG_AUTOMATED_AMMUNITION_MODE, automatedAmmunitionMode().serializedName());
        tag.putInt(TAG_WINDING_TIME, windingTime());
        tag.putInt(TAG_WINDING_TOTAL, windingTotal());
        tag.putFloat(TAG_SHOT_POWER, shotPower());
        tag.putBoolean(TAG_ATTACK_HAPPENED, attackHappened());
    }

    void load(CompoundTag tag) {
        if (tag.contains(TAG_COOLDOWN)) {
            setCooldown(tag.getInt(TAG_COOLDOWN));
        }
        if (tag.contains(TAG_COOLDOWN_TOTAL)) {
            cooldownTotalTicks = Math.max(cooldown(), tag.getInt(TAG_COOLDOWN_TOTAL));
        }
        if (tag.contains(TAG_LOAD_STAGE)) {
            setLoadStage(tag.getInt(TAG_LOAD_STAGE));
        }
        if (tag.contains(TAG_AMMO_LOADED)) {
            setAmmunition(tag.getString(TAG_AMMO_LOADED));
        }
        if (tag.contains(TAG_SCATTERSHOT_COUNT)) {
            setScattershotCount(tag.getInt(TAG_SCATTERSHOT_COUNT));
        }
        if (tag.contains(TAG_AUTOMATED_AMMUNITION_MODE)) {
            setAutomatedAmmunitionMode(SiegeAmmunitionMode.fromSerializedName(
                    tag.getString(TAG_AUTOMATED_AMMUNITION_MODE)));
        }
        if (tag.contains(TAG_WINDING_TIME)) {
            setWindingTime(tag.getInt(TAG_WINDING_TIME));
        }
        if (tag.contains(TAG_WINDING_TOTAL)) {
            setWindingTotal(tag.getInt(TAG_WINDING_TOTAL));
        }
        if (tag.contains(TAG_SHOT_POWER)) {
            setShotPower(tag.getFloat(TAG_SHOT_POWER));
        }
        if (tag.contains(TAG_ATTACK_HAPPENED)) {
            setAttackHappened(tag.getBoolean(TAG_ATTACK_HAPPENED));
        }
    }

    boolean tickTimers() {
        int remaining = cooldown();
        if (remaining > 0) setCooldown(remaining - 1);
        int winding = windingTime();
        if (winding <= 0) return false;
        setWindingTime(winding - 1);
        return windingComplete();
    }

    void setCooldown(int ticks) {
        int current = cooldown();
        int normalized = Math.max(0, ticks);
        if (normalized > current) {
            cooldownTotalTicks = normalized;
        } else if (normalized == 0) {
            cooldownTotalTicks = 0;
        }
        data.set(AbstractSiegeEntity.COOLDOWN, normalized);
    }

    int cooldown() {
        return data.get(AbstractSiegeEntity.COOLDOWN);
    }

    int cooldownTotalTicks() {
        return cooldownTotalTicks;
    }

    int cooldownElapsedTicks() {
        return Math.max(0, cooldownTotalTicks - cooldown());
    }

    void setLoadStage(int stage) {
        data.set(AbstractSiegeEntity.LOAD_STAGE, Math.max(0, stage));
    }

    int loadStage() {
        return data.get(AbstractSiegeEntity.LOAD_STAGE);
    }

    void setAmmunition(String ammunition) {
        data.set(AbstractSiegeEntity.AMMO_LOADED, ammunition == null ? "" : ammunition);
    }

    String ammunition() {
        return data.get(AbstractSiegeEntity.AMMO_LOADED);
    }

    boolean hasAmmunition() {
        return !ammunition().isEmpty();
    }

    void setScattershotCount(int count) {
        data.set(AbstractSiegeEntity.SCATTERSHOT_COUNT, Math.max(0, count));
    }

    int scattershotCount() {
        return data.get(AbstractSiegeEntity.SCATTERSHOT_COUNT);
    }

    void setAutomatedAmmunitionMode(SiegeAmmunitionMode mode) {
        SiegeAmmunitionMode resolved = mode == null ? SiegeAmmunitionMode.AUTO : mode;
        data.set(AbstractSiegeEntity.AUTOMATED_AMMUNITION_MODE, resolved.serializedName());
    }

    SiegeAmmunitionMode automatedAmmunitionMode() {
        return SiegeAmmunitionMode.fromSerializedName(data.get(AbstractSiegeEntity.AUTOMATED_AMMUNITION_MODE));
    }

    void setWindingTime(int ticks) {
        int normalized = Math.max(0, ticks);
        if (normalized > windingTime()) {
            setWindingTotal(normalized);
        }
        data.set(AbstractSiegeEntity.WINDING_TIME, normalized);
    }

    int windingTime() {
        return data.get(AbstractSiegeEntity.WINDING_TIME);
    }

    void setWindingTotal(int ticks) {
        data.set(AbstractSiegeEntity.WINDING_TOTAL, Math.max(0, ticks));
    }

    int windingTotal() {
        return data.get(AbstractSiegeEntity.WINDING_TOTAL);
    }

    boolean windingComplete() {
        return windingTime() <= 0;
    }

    void setShotPower(float power) {
        data.set(AbstractSiegeEntity.SHOT_POWER, Mth.clamp(power, MINIMUM_SHOT_POWER, MAXIMUM_SHOT_POWER));
    }

    float shotPower() {
        return data.get(AbstractSiegeEntity.SHOT_POWER);
    }

    void cycleShotPower() {
        float next = shotPower() + SHOT_POWER_STEP;
        if (next > MAXIMUM_SHOT_POWER + 0.001F) {
            next = MINIMUM_SHOT_POWER;
        }
        setShotPower(Math.round(next * 10.0F) / 10.0F);
    }

    String shotPowerBar() {
        int width = 10;
        int filled = Math.round((shotPower() - MINIMUM_SHOT_POWER) / SHOT_POWER_STEP) + 1;
        filled = Math.max(1, Math.min(width, filled));
        return "[" + "#".repeat(filled) + "-".repeat(width - filled) + "]";
    }

    void setAttackHappened(boolean happened) {
        data.set(AbstractSiegeEntity.ATTACK_HAPPENED, happened);
    }

    boolean attackHappened() {
        return data.get(AbstractSiegeEntity.ATTACK_HAPPENED);
    }

    SiegeOperationState operationState(boolean loading) {
        if (loading) {
            return SiegeOperationState.LOADING;
        }
        if (cooldown() > 0) {
            return SiegeOperationState.COOLDOWN;
        }
        if (!hasAmmunition()) {
            return SiegeOperationState.IDLE;
        }
        if (!windingComplete()) {
            return SiegeOperationState.WINDING;
        }
        return SiegeOperationState.READY;
    }
}
