package me.mss1r.siegeworks.client.audio;

import me.mss1r.siegeworks.entity.projectile.CannonProjectile;
import me.mss1r.siegeworks.entity.projectile.GiantCannonProjectile;
import me.mss1r.siegeworks.entity.projectile.ScattershotProjectile;
import me.mss1r.siegeworks.entity.projectile.TrebuchetProjectile;
import me.mss1r.siegeworks.registry.SiegeworksSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;

import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.Map;

public final class ProjectileFlightSoundController {
    private static final double MIN_FLIGHT_SPEED_SQR = 0.03D * 0.03D;
    private static final int FADE_OUT_TICKS = 10;
    private static final Map<Entity, ProjectileFlightSoundInstance> ACTIVE = new IdentityHashMap<>();

    private static final Map<Entity, FlightSoundProfile> PROJECTILES = new IdentityHashMap<>();
    private static final FlightSoundProfile TREBUCHET = new FlightSoundProfile(0.95F, 0.95F);
    private static final FlightSoundProfile GIANT_CANNON = new FlightSoundProfile(1.35F, 0.62F);
    private static final FlightSoundProfile CANNON = new FlightSoundProfile(1.05F, 0.78F);
    private static ClientLevel trackedLevel;

    private ProjectileFlightSoundController() {
    }

    public static void track(Entity entity) {
        FlightSoundProfile profile = profileFor(entity);
        if (profile == null || !(entity.level() instanceof ClientLevel level)) return;
        if (level != trackedLevel) {
            clear();
            trackedLevel = level;
        }
        PROJECTILES.put(entity, profile);
    }

    public static void tick(Minecraft minecraft) {
        ClientLevel level = minecraft.level;
        if (level != trackedLevel) {
            clear();
            trackedLevel = level;
        }
        if (level == null) {
            return;
        }

        Iterator<Map.Entry<Entity, ProjectileFlightSoundInstance>> iterator = ACTIVE.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Entity, ProjectileFlightSoundInstance> entry = iterator.next();
            if (entry.getKey().isRemoved() && (entry.getValue().isStopped()
                    || !minecraft.getSoundManager().isActive(entry.getValue()))) {
                iterator.remove();
            }
        }

        Iterator<Map.Entry<Entity, FlightSoundProfile>> projectiles = PROJECTILES.entrySet().iterator();
        while (projectiles.hasNext()) {
            var entry = projectiles.next();
            Entity entity = entry.getKey();
            if (entity.isRemoved() || entity.level() != level || level.getEntity(entity.getId()) != entity) {
                projectiles.remove();
                continue;
            }
            if (ACTIVE.containsKey(entity)
                    || entity.tickCount < 1 || entity.getDeltaMovement().lengthSqr() < MIN_FLIGHT_SPEED_SQR) {
                continue;
            }

            ProjectileFlightSoundInstance sound = new ProjectileFlightSoundInstance(entity, entry.getValue());
            ACTIVE.put(entity, sound);
            minecraft.getSoundManager().play(sound);
        }
    }

    private static FlightSoundProfile profileFor(Entity entity) {
        if (entity instanceof TrebuchetProjectile) {
            return TREBUCHET;
        }
        if (entity instanceof GiantCannonProjectile) {
            return GIANT_CANNON;
        }
        if (entity instanceof CannonProjectile && !(entity instanceof ScattershotProjectile)) {
            return CANNON;
        }
        return null;
    }

    public static void clear() {
        ACTIVE.values().forEach(ProjectileFlightSoundInstance::stopNow);
        ACTIVE.clear();
        PROJECTILES.clear();
        trackedLevel = null;
    }

    private record FlightSoundProfile(float volume, float pitch) {
    }

    private static final class ProjectileFlightSoundInstance extends AbstractTickableSoundInstance {
        private final Entity projectile;
        private final float fullVolume;
        private int stillTicks;
        private int fadeTicks = FADE_OUT_TICKS;

        private ProjectileFlightSoundInstance(Entity projectile, FlightSoundProfile profile) {
            super(SiegeworksSounds.PROJECTILE_FLIGHT.get(), SoundSource.PLAYERS, RandomSource.create());
            this.projectile = projectile;
            this.fullVolume = profile.volume();
            this.volume = fullVolume;
            this.pitch = profile.pitch();
            this.looping = true;
            this.delay = 0;
            updatePosition();
        }

        @Override
        public boolean canPlaySound() {
            return !projectile.isSilent();
        }

        @Override
        public void tick() {
            if (projectile.isRemoved()) {
                fadeOut();
                return;
            }

            updatePosition();
            if (projectile.tickCount > 2 && projectile.getDeltaMovement().y <= 0.0D) {
                fadeOut();
                return;
            }

            if (projectile.getDeltaMovement().lengthSqr() < MIN_FLIGHT_SPEED_SQR) {
                if (++stillTicks >= 3) {
                    fadeOut();
                    return;
                }
            } else {
                stillTicks = 0;
            }
        }

        private void fadeOut() {
            fadeTicks--;
            if (fadeTicks <= 0) {
                volume = 0.0F;
                stop();
                return;
            }
            volume = fullVolume * fadeTicks / FADE_OUT_TICKS;
        }

        private void updatePosition() {
            x = projectile.getX();
            y = projectile.getY();
            z = projectile.getZ();
        }

        private void stopNow() {
            stop();
        }
    }
}
