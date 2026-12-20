package me.mss1r.siegeworks.integration.dynamiclights;

import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import toni.sodiumdynamiclights.DynamicLightSource;
import toni.sodiumdynamiclights.SodiumDynamicLights;

final class SodiumLight implements DynamicLightSource {
    private final SiegeLights.Point point;
    private Vec3 previous;
    private int brightness;

    static Runnable attach(SiegeLights.Point point) {
        var lights = SodiumDynamicLights.get();
        if (!lights.config.getDynamicLightsMode().isEnabled()) return null;
        var source = new SodiumLight(point);
        lights.addLightSource(source);
        return () -> lights.removeLightSource(source);
    }

    private SodiumLight(SiegeLights.Point point) {
        this.point = point;
    }

    @Override public double sdl$getDynamicLightX() { return point.at.x; }
    @Override public double sdl$getDynamicLightY() { return point.at.y; }
    @Override public double sdl$getDynamicLightZ() { return point.at.z; }
    @Override public int sdl$getLuminance() { return point.brightness; }
    @Override public Level sdl$getDynamicLightLevel() { return point.level; }
    @Override public void sdl$resetDynamicLight() { brightness = -1; }
    @Override public void sdl$dynamicLightTick() {}
    @Override public boolean sdl$shouldUpdateDynamicLight() {
        return previous == null || brightness != point.brightness || previous.distanceToSqr(point.at) >= .0625;
    }

    @Override
    public boolean sodium_dynamic_lights$updateDynamicLight(LevelRenderer renderer) {
        if (!sdl$shouldUpdateDynamicLight()) return false;
        Vec3 at = point.at;
        rebuild(renderer, at, null);
        // A moving wick can leave a lit section behind.
        if (previous != null && !previous.equals(at)) rebuild(renderer, previous, at);
        previous = at;
        brightness = point.brightness;
        return true;
    }

    @Override
    public void sodium_dynamic_lights$scheduleTrackedChunksRebuild(LevelRenderer renderer) {
        if (previous != null) rebuild(renderer, previous, null);
        previous = null;
    }

    // 1.x used the old mod id as the prefix for these two interface methods.
    public boolean sodiumdynamiclights$updateDynamicLight(LevelRenderer renderer) {
        return sodium_dynamic_lights$updateDynamicLight(renderer);
    }

    public void sodiumdynamiclights$scheduleTrackedChunksRebuild(LevelRenderer renderer) {
        sodium_dynamic_lights$scheduleTrackedChunksRebuild(renderer);
    }

    // Sodium samples block centers up to 7.75 blocks away. Its API takes section coordinates.
    private static void rebuild(LevelRenderer renderer, Vec3 at, Vec3 skip) {
        for (int x = min(at.x); x <= max(at.x); x++) {
            for (int y = min(at.y); y <= max(at.y); y++) {
                for (int z = min(at.z); z <= max(at.z); z++) {
                    if (skip != null && x >= min(skip.x) && x <= max(skip.x)
                            && y >= min(skip.y) && y <= max(skip.y)
                            && z >= min(skip.z) && z <= max(skip.z)) continue;
                    SodiumDynamicLights.scheduleChunkRebuild(renderer, x, y, z);
                }
            }
        }
    }

    private static int min(double coordinate) { return SectionPos.blockToSectionCoord(coordinate - 7.75); }
    private static int max(double coordinate) { return SectionPos.blockToSectionCoord(coordinate + 7.75); }
}
