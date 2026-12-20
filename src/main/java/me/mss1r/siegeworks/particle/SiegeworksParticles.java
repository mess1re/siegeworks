package me.mss1r.siegeworks.particle;

import me.mss1r.axiomata.ballistics.particle.ParticleEffects;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

public final class SiegeworksParticles {
    private SiegeworksParticles() {}

    // Use the gun's standard shot even when the barrel is full of grapeshot.
    public static void muzzleBlast(ServerLevel level, Vec3 origin, Vec3 direction, int caliberMm) {
        double scale = muzzleScale(caliberMm);
        ParticleEffects.muzzleBlast(level, origin, direction, scale, 64 + 98 * scale);
    }

    public static double muzzleScale(int caliberMm) {
        // A wider bore adds more volume than reach. Cap the size to fit the particle's render bounds.
        return Math.min(2, Math.pow(Math.max(1, caliberMm) / 120.0, .64));
    }
}
