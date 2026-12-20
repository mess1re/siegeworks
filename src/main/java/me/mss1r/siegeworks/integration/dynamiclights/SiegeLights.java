package me.mss1r.siegeworks.integration.dynamiclights;

import dev.architectury.platform.Platform;
import me.mss1r.axiomata.ballistics.client.particle.FlashEvents;
import me.mss1r.siegeworks.config.SiegeworksClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

public final class SiegeLights {
    private static final int MAX_FLIGHT_LIGHTS = 6;
    private static final List<Point> active = new ArrayList<>();
    private static Function<Point, Runnable> attach;

    private SiegeLights() {}

    public static void initialize() {
        FlashEvents.SHOT.register((level, x, y, z, dx, dy, dz, scale, volley) -> {
            if (volley) volley(level, x, y, z, dx, dy, dz);
            else flash(level, x, y, z, scale >= .5f ? Effect.GUN : Effect.HANDHELD);
        });
        FlashEvents.BURST.register((level, x, y, z) -> flash(level, x, y, z, Effect.BURST));
        // Sodium steps aside when Lamb is installed. Lamb calls our entrypoint itself.
        if (Platform.isModLoaded("lambdynlights")) return;
        if (Platform.isModLoaded("sodium_dynamic_lights") || Platform.isModLoaded("sodiumdynamiclights")) {
            attach = SodiumLight::attach;
        }
    }

    static void setAdapter(Function<Point, Runnable> adapter) {
        attach = adapter;
    }

    public enum Effect {
        GUN(15, 15, 11, 6, 3),
        HANDHELD(12, 9, 4),
        VOLLEY(14, 14, 14, 14, 14, 14, 12, 10, 8, 6, 4, 2),
        VOLLEY_FRONT(13, 13, 13, 13, 13, 13, 11, 9, 7, 5, 3, 1),
        FLIGHT(9),
        WICK(8, 8),
        BURST(15, 15, 13, 10, 7, 4, 2);

        final int[] levels;

        Effect(int... levels) {
            this.levels = levels;
        }

        boolean isVolley() {
            return this == VOLLEY || this == VOLLEY_FRONT;
        }
    }

    public static void volley(Level level, double x, double y, double z, double dx, double dy, double dz) {
        if (!nearby(level, x, y, z) || !SiegeworksClientConfig.hwachaLights()) return;
        // The light engines take the max, so stacking lights at the rack only lights one small spot.
        // Keep both pools in place as the individual shots refresh them.
        emit(level, x - dx * .65, y - dy * .65, z - dz * .65, Effect.VOLLEY);
        emit(level, x + dx * 3, y + dy * 3, z + dz * 3, Effect.VOLLEY_FRONT);
    }

    public static void flash(Level level, double x, double y, double z, Effect effect) {
        if (!nearby(level, x, y, z)) return;
        emit(level, x, y, z, effect);
    }

    private static void emit(Level level, double x, double y, double z, Effect effect) {
        for (Point point : active) {
            if (point.level == level && point.effect == effect && point.at.distanceToSqr(x, y, z) < 9) {
                point.refresh(point.at);
                return;
            }
        }
        add(new Point(level, new Vec3(x, y, z), effect, null));
    }

    public static void wick(Level level, Object holder, Vec3 at) {
        if (nearby(level, at.x, at.y, at.z)) follow(level, holder, at, Effect.WICK);
    }

    public static void flight(Level level, Object holder, Vec3 tail) {
        if (nearby(level, tail.x, tail.y, tail.z) && SiegeworksClientConfig.hwachaLights()) {
            follow(level, holder, tail, Effect.FLIGHT);
        }
    }

    static void follow(Level level, Object holder, Vec3 at, Effect effect) {
        int count = 0;
        boolean overlaps = false;
        for (Point point : active) {
            if (point.level != level || point.effect != effect) continue;
            if (point.holder == holder) {
                point.refresh(at);
                return;
            }
            count++;
            if (point.at.distanceToSqr(at) < 2.25) overlaps = true;
        }
        // Nearby tails already share a pool of light. Keep slots for flashes and fuses.
        if (effect == Effect.FLIGHT && (overlaps || count >= MAX_FLIGHT_LIGHTS)) return;
        add(new Point(level, at, effect, holder));
    }

    private static boolean nearby(Level level, double x, double y, double z) {
        if (attach == null) return false;
        Minecraft client = Minecraft.getInstance();
        return client.level == level && client.gameRenderer.getMainCamera().getPosition().distanceToSqr(x, y, z) < 48 * 48;
    }

    private static void add(Point point) {
        if (active.size() >= 16) return;
        point.detach = attach.apply(point);
        if (point.detach != null) active.add(point);
    }

    public static void tick(Minecraft client) {
        if (active.isEmpty()) return;
        for (int i = active.size() - 1; i >= 0; i--) {
            Point point = active.get(i);
            if (point.level != client.level || (!client.isPaused() && !point.advance())) {
                active.remove(i).remove();
            }
        }
    }

    public static void clear() {
        active.forEach(Point::remove);
        active.clear();
    }

    static final class Point {
        final Level level;
        final Object holder;
        final Effect effect;
        volatile Vec3 at;
        volatile int brightness;
        private int age;
        private Runnable detach;

        Point(Level level, Vec3 at, Effect effect, Object holder) {
            this.level = level;
            this.holder = holder;
            this.effect = effect;
            this.at = at;
            brightness = effect.isVolley() ? 2 : effect.levels[0];
            age = -1;
        }

        void refresh(Vec3 position) {
            // Let the sparks move without rebuilding the ground lighting as a short wick burns down.
            if (effect != Effect.WICK || at.distanceToSqr(position) >= .0625) at = position;
            // Shots arrive two ticks apart. Extend the glow without restarting the fade-in.
            if (!effect.isVolley()) brightness = effect.levels[0];
            age = -1;
        }

        boolean advance() {
            if (++age >= effect.levels.length) return false;
            int target = effect.levels[age];
            brightness = effect.isVolley() ? Math.min(brightness + 2, target) : target;
            return true;
        }

        void remove() {
            brightness = 0;
            detach.run();
        }
    }
}
