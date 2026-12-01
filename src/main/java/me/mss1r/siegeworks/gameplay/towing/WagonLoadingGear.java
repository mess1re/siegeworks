package me.mss1r.siegeworks.gameplay.towing;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import me.mss1r.axiomata.collision.CollisionPose;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

public final class WagonLoadingGear {
    private static final String RESOURCE = "/assets/siegeworks/animations/cargo_wagon.animation.json";
    private static final JsonObject OPEN = loadOpeningAnimation();
    public static final int DURATION = Math.round(OPEN.get("animation_length").getAsFloat() * 20.0F);

    private WagonLoadingGear() {
    }

    public enum Part {
        TAILGATE("tailgate"),
        LEFT_RAMP("ramp_left"),
        RIGHT_RAMP("ramp_right"),
        LEFT_CHOCK("chock_left"),
        RIGHT_CHOCK("chock_right");

        private final String bone;
        private final List<Key> position;
        private final List<Key> rotation;

        Part(String bone) {
            this.bone = bone;
            JsonObject tracks = OPEN.getAsJsonObject("bones").getAsJsonObject(bone);
            position = readKeys(tracks.getAsJsonObject("position"), false);
            rotation = readKeys(tracks.getAsJsonObject("rotation"), true);
        }

        public String bone() {
            return bone;
        }

        public Pose at(float tick) {
            return new Pose(sample(position, tick), sample(rotation, tick));
        }
    }

    public record Pose(Vec3 position, Vec3 rotation) {
        public CollisionPose collisionPose(Vec3 pivot) {
            return CollisionPose.fromGeckoBoneX(pivot, (float) rotation.x * Mth.DEG_TO_RAD)
                    .then(CollisionPose.aroundY(pivot, (float) rotation.y * Mth.DEG_TO_RAD))
                    .then(CollisionPose.fromGeckoBonePosition(new Vec3(-position.x, position.y, position.z)));
        }
    }

    private static JsonObject loadOpeningAnimation() {
        try (var stream = Objects.requireNonNull(WagonLoadingGear.class.getResourceAsStream(RESOURCE), RESOURCE);
             var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject()
                    .getAsJsonObject("animations").getAsJsonObject("loading_open");
        } catch (IOException exception) {
            throw new IllegalStateException("Could not read wagon loading animation", exception);
        }
    }

    private static List<Key> readKeys(JsonObject track, boolean rotation) {
        if (track == null) return List.of();
        if (track.has("vector")) return List.of(new Key(0.0F, vector(track, rotation)));
        return track.entrySet().stream()
                .map(entry -> new Key(Float.parseFloat(entry.getKey()) * 20.0F,
                        vector(entry.getValue().getAsJsonObject(), rotation)))
                .sorted(Comparator.comparingDouble(Key::tick))
                .toList();
    }

    private static Vec3 vector(JsonObject point, boolean rotation) {
        JsonArray value = point.getAsJsonArray("vector");
        // The GeckoLib animation loader mirrors X/Y for rotations, and leaves position channels intact.
        double sign = rotation ? -1.0D : 1.0D;
        return new Vec3(sign * value.get(0).getAsDouble(), sign * value.get(1).getAsDouble(), value.get(2).getAsDouble());
    }

    private static Vec3 sample(List<Key> keys, float tick) {
        if (keys.isEmpty()) return Vec3.ZERO;
        Key previous = keys.get(0);
        for (Key next : keys) {
            if (tick <= previous.tick) return previous.value;
            if (tick <= next.tick) {
                return previous.value.lerp(next.value, (tick - previous.tick) / (next.tick - previous.tick));
            }
            previous = next;
        }
        return previous.value;
    }

    private record Key(float tick, Vec3 value) {}
}
