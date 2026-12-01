package me.mss1r.siegeworks.gameplay.firearm;

import java.util.stream.IntStream;

/** Barrel-relative stroke timing from the ordinary RAM clips, shared by sounds and EF. */
public enum FirearmRamming {
    HAND_CANNON(new float[][]{
            {0, 0}, {.232558F, 0}, {.262458F, 1F / 3},
            {.318937F, 1F / 3}, {.348837F, 2F / 3},
            {.405316F, 2F / 3}, {.431894F, 1},
            {.455150F, 1}, {.475083F, 27F / 31},
            {.478405F, 27F / 31}, {.495017F, 1},
            {.508306F, 1}, {.531561F, 27F / 31}, {.551495F, 1},
            {.604651F, 1}, {.641196F, 2F / 3},
            {.684385F, 2F / 3}, {.720930F, 1F / 3},
            {.760797F, 1F / 3}, {.800664F, 0},
            {.833887F, 0}, {.877076F, -.1672F}
    }),
    ARQUEBUS(new float[][]{
            {0, 0}, {.172070F, 0}, {.197007F, 2F / 9},
            {.239401F, 2F / 9}, {.261845F, 4F / 9},
            {.304239F, 4F / 9}, {.326683F, 6F / 9},
            {.369077F, 6F / 9}, {.391521F, 8F / 9},
            {.433915F, 8F / 9}, {.453865F, 1},
            {.471322F, 1}, {.488778F, 14F / 15}, {.501247F, 1},
            {.511222F, 1}, {.528678F, 14F / 15}, {.543641F, 1},
            {.581047F, 1}, {.610973F, 7F / 9},
            {.640898F, 7F / 9}, {.670823F, 5F / 9},
            {.700748F, 5F / 9}, {.730673F, 3F / 9},
            {.760599F, 3F / 9}, {.790524F, 1F / 9},
            {.822943F, 1F / 9}, {.850374F, 0},
            {.875312F, 0}, {.907731F, -.10978F}
    });

    private final float[][] keys;
    private final int[] strokes;
    private final float withdrawStart;

    FirearmRamming(float[][] keys) {
        this.keys = keys;
        strokes = IntStream.range(0, keys.length - 1)
                .filter(i -> keys[i + 1][1] > keys[i][1]).toArray();
        withdrawStart = keys[strokes[strokes.length - 1] + 2][0];
    }

    public static FirearmRamming forWeapon(boolean matchlock) {
        return matchlock ? ARQUEBUS : HAND_CANNON;
    }

    public int strokeCount() { return strokes.length; }

    public int strokeTick(int stroke, int duration) {
        return (int) Math.ceil(keys[strokes[stroke]][0] * duration);
    }

    public boolean isTamping(int stroke) {
        return stroke >= strokes.length - 2;
    }

    public int withdrawTick(int duration) {
        return (int) Math.ceil(withdrawStart * duration);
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

    /** Regripping advances during feeding, then stays fixed for the short tamping strokes. */
    public float feed(float progress) {
        float deepest = insertion(progress);
        for (float[] key : keys) {
            if (key[0] > progress) break;
            deepest = Math.max(deepest, key[1]);
        }
        return deepest;
    }

    public float withdrawal(float progress) {
        return progress < withdrawStart ? 0 : Math.min(1, 1 - insertion(progress));
    }
}
