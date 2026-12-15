package me.mss1r.siegeworks.entity.base;

import me.mss1r.axiomata.collision.StructureLoad;
import me.mss1r.siegeworks.config.SiegeworksServerConfig;
import me.mss1r.siegeworks.data.profile.SiegeProfileCatalogs;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.Attributes;

final class SiegeDurability {
    private static final String PENDING_OVERLOAD = "PendingOverloadDamage";

    private final AbstractSiegeEntity siege;
    private float lastBuildProgress = -1.0F;
    private float accumulatedOverloadDamage;

    SiegeDurability(AbstractSiegeEntity siege) {
        this.siege = siege;
    }

    void save(CompoundTag tag) {
        if (accumulatedOverloadDamage > 0) tag.putFloat(PENDING_OVERLOAD, accumulatedOverloadDamage);
    }

    void load(CompoundTag tag) {
        float pending = tag.getFloat(PENDING_OVERLOAD);
        accumulatedOverloadDamage = Float.isFinite(pending) ? Math.max(0, pending) : 0;
    }

    void tickHealth() {
        boolean built = siege.isFullyBuilt();
        if (built) followProfileHealth();
        followConstructionHealth(built ? 1.0F : Math.max(0.1F, siege.buildProgress().workDone()));
        keepBurning();
    }

    void tickLoad() {
        if (siege.tickCount % 5 != 0) return;
        double capacity = SiegeProfileCatalogs.ENGINES.forEntity(siege.getType()).maxSupportedMassKg();
        double excess = StructureLoad.supportedMassKg(siege) / capacity - 1.0;
        if (excess > 0) {
            accumulatedOverloadDamage += (float) (siege.getMaxHealth() * excess * 0.25
                    * SiegeworksServerConfig.overloadRate());
        }
        if (siege.tickCount % 20 == 0 && accumulatedOverloadDamage > 0) {
            siege.hurt(siege.damageSources().generic(), accumulatedOverloadDamage);
            accumulatedOverloadDamage = 0;
        }
    }

    private void followConstructionHealth(float share) {
        if (lastBuildProgress < 0.0F) {
            lastBuildProgress = share;
            siege.setHealth(Math.min(siege.getHealth(), siege.getMaxHealth() * share));
            return;
        }
        // Add only the new work. Filling to the cap would heal damage between hammer hits.
        if (share != lastBuildProgress) {
            float gain = (share - lastBuildProgress) * siege.getMaxHealth();
            siege.setHealth(Mth.clamp(siege.getHealth() + gain, 1.0F, siege.getMaxHealth() * share));
            lastBuildProgress = share;
        }
    }

    private void keepBurning() {
        if (!siege.isOnFire() || siege.fireImmune()) {
            return;
        }
        if (siege.isInWaterRainOrBubble()) {
            siege.clearFire();
        } else if (siege.getRemainingFireTicks() < 25) {
            // Vanilla checks fire damage every 20 ticks. Keep the timer in phase.
            siege.setRemainingFireTicks(siege.getRemainingFireTicks() + 20);
        }
    }

    /** Applies the profile's max health, keeping the current health fraction. */
    private void followProfileHealth() {
        SiegeProfileCatalogs.ENGINES.forEntity(siege.getType()).maxHealth().ifPresent(wanted -> {
            AttributeInstance maxHealth = siege.getAttribute(Attributes.MAX_HEALTH);
            if (maxHealth == null || Math.abs(maxHealth.getBaseValue() - wanted) < 1.0E-4D) {
                return;
            }
            float share = siege.getMaxHealth() > 0.0F ? siege.getHealth() / siege.getMaxHealth() : 1.0F;
            maxHealth.setBaseValue(wanted);
            siege.setHealth(siege.getMaxHealth() * share);
        });
    }
}
