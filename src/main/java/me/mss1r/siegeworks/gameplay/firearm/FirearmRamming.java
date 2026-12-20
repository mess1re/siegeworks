package me.mss1r.siegeworks.gameplay.firearm;

import java.util.stream.IntStream;

// Both clips use the same motion. Stretch the cues with the clip duration.
public final class FirearmRamming {
    public static final FirearmRamming RAM = new FirearmRamming(139, new float[][]{
            {0F, 0.000F}, {30F, 0.000F}, {34.8F, 0.215F},
            {39F, 0.215F}, {42F, 0.430F}, {45F, 0.430F},
            {48F, 0.660F}, {50.75F, 0.660F}, {54F, 0.880F},
            {59F, 0.880F}, {63F, 1.000F}, {68F, 0.940F},
            {71F, 1.000F}, {77F, 1.000F}, {82F, 0.780F},
            {85F, 0.780F}, {88.5F, 0.550F}, {91F, 0.550F},
            {94.5F, 0.320F}, {98F, 0.320F}, {102F, 0.090F},
            {105F, 0.090F}, {110.5F, 0.000F}, {114F, 0.000F},
            {116F, -0.080F}
    });

    private final float[][] keys;
    private final int[] strokes;
    private final int[] pulls;

    private FirearmRamming(int ticks, float[][] keys) {
        for (float[] key : keys) key[0] /= ticks;
        this.keys = keys;
        strokes = IntStream.range(0, keys.length - 1)
                .filter(i -> keys[i + 1][1] > keys[i][1]).toArray();
        // Skip the rebound between taps and the free movement past the muzzle.
        pulls = IntStream.range(strokes[strokes.length - 1] + 1, keys.length - 1)
                .filter(i -> keys[i][1] > 0 && keys[i + 1][1] < keys[i][1]).toArray();
    }

    public int strokeCount() { return strokes.length; }

    public int strokeTick(int stroke, int duration) {
        return (int) Math.ceil(keys[strokes[stroke]][0] * duration);
    }

    public int contactTick(int stroke, int duration) {
        return Math.round(keys[strokes[stroke] + 1][0] * duration);
    }

    public boolean isTamping(int stroke) {
        return stroke >= strokes.length - 2;
    }

    public int pullCount() { return pulls.length; }

    public int pullTick(int pull, int duration) {
        return Math.round(keys[pulls[pull]][0] * duration);
    }

    public float alignedAt() { return keys[strokes[0]][0]; }

    public float clearedAt() { return keys[keys.length - 1][0]; }

    public float insertion(float progress) {
        for (int i = 1; i < keys.length; i++) {
            if (progress > keys[i][0]) continue;
            float[] from = keys[i - 1], to = keys[i];
            float t = Math.max(0, (progress - from[0]) / (to[0] - from[0]));
            t = t * t * (3 - 2 * t);
            return from[1] + (to[1] - from[1]) * t;
        }
        return keys[keys.length - 1][1];
    }
}
