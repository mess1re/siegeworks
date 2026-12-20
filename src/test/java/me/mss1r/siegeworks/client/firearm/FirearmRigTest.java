package me.mss1r.siegeworks.client.firearm;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import me.mss1r.siegeworks.gameplay.firearm.FirearmRamming;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class FirearmRigTest {
    @Test void arquebusHandOffs() throws Exception {
        JsonObject clips = clips("arquebus");
        JsonObject previous = null;
        for (String action : new String[]{"PREPARE", "POWDER", "BALL", "RAM", "WIND", "PRIME", "SET_LOCK"}) {
            JsonArray frames = clips.getAsJsonObject(action).getAsJsonArray("frames");
            if (previous != null) {
                JsonObject start = frames.get(0).getAsJsonObject();
                for (String part : new String[]{"torso", "head", "right_arm", "left_arm", "weapon"}) {
                    assertEquals(previous.get(part), start.get(part), action + " / " + part);
                }
            }
            previous = frames.get(frames.size() - 1).getAsJsonObject();
        }
    }

    @Test void ramrodPulls() {
        var motion = FirearmRamming.RAM;
        for (int duration : new int[]{139, 150}) {
            assertEquals(5, motion.pullCount());
            for (int i = 0; i < motion.pullCount(); i++) {
                int tick = motion.pullTick(i, duration);
                assertTrue(motion.insertion((tick + 2F) / duration) < motion.insertion((float) tick / duration));
            }
        }
    }

    @Test void ramrodCueTiming() throws Exception {
        for (String gun : new String[]{"hand_cannon", "arquebus"}) {
            var clip = clips(gun).getAsJsonObject("RAM");
            var frames = clip.getAsJsonArray("frames");
            var times = clip.getAsJsonArray("times");
            float length = times.get(times.size() - 1).getAsFloat();
            boolean wheellock = gun.equals("arquebus");
            var motion = FirearmRamming.RAM;
            int duration = me.mss1r.siegeworks.gameplay.firearm.FirearmActions.duration(
                    me.mss1r.siegeworks.gameplay.firearm.FirearmLoad.Operation.RAM, wheellock);
            float muzzle = wheellock ? 20.25F : 14.95F;
            float deepest = Float.POSITIVE_INFINITY;
            float[] depth = new float[frames.size()];
            boolean[] aligned = new boolean[frames.size()];
            for (int i = 0; i < frames.size(); i++) {
                var frame = frames.get(i).getAsJsonObject();
                var weapon = frame.getAsJsonArray("weapon");
                var rod = frame.getAsJsonArray("ramrod");
                var inverse = rotation(weapon).conjugate();
                var tip = position(rod);
                assertEquals(.7F, rod.get(7).getAsFloat(), .001F, gun + ": ramrod scale");
                tip.add(rotation(rod).transform(new Vector3f(0,0,23.8F * rod.get(7).getAsFloat())));
                depth[i] = inverse.transform(tip.sub(position(weapon)))
                        .div(weapon.get(7).getAsFloat()).z;
                aligned[i] = inverse.transform(rotation(rod).transform(new Vector3f(0, 0, -1))).z > .999F;
                if (aligned[i]) deepest = Math.min(deepest, depth[i]);
            }
            int pushes = 0;
            boolean pushing = false;
            for (int i = 1; i < frames.size(); i++) {
                boolean inward = aligned[i] && aligned[i - 1] && depth[i - 1] <= muzzle + .001F
                        && depth[i - 1] - depth[i] > .002F;
                if (inward && !pushing) {
                    assertTrue(pushes < motion.strokeCount(), gun + ": silent push at frame " + i);
                    float tick = times.get(i - 1).getAsFloat() / length * duration;
                    assertEquals(tick, motion.strokeTick(pushes++, duration), 1.5F,
                            gun + ": sound misses the start of a push");
                }
                pushing = inward;
                float progress = times.get(i).getAsFloat() / length;
                if (aligned[i] && progress >= motion.alignedAt() && progress <= motion.clearedAt()) {
                    float insertion = (muzzle - depth[i]) / (muzzle - deepest);
                    assertEquals(insertion, motion.insertion(progress), .06F,
                            gun + ": sound curve loses the authored stroke at frame " + i);
                }
            }
            assertEquals(pushes, motion.strokeCount(), gun + ": extra ramrod sound");
        }
    }

    @Test void panCover() throws Exception {
        var lock = clips("arquebus_parts");
        var prime = lock.getAsJsonObject("PRIME").getAsJsonArray("frames");
        var fire = lock.getAsJsonObject("FIRE").getAsJsonArray("frames");
        var opened = prime.get(prime.size()/2).getAsJsonObject().getAsJsonArray("pan_lid");
        var closed = prime.get(prime.size()-1).getAsJsonObject().getAsJsonArray("pan_lid");
        assertEquals(-.85F, position(closed).z - position(opened).z, .001F);
        assertEquals(closed, prime.get(0).getAsJsonObject().get("pan_lid"));
        assertEquals(closed, fire.get(0).getAsJsonObject().get("pan_lid"));
        assertEquals(opened, fire.get(fire.size()-1).getAsJsonObject().get("pan_lid"));
    }

    @Test void lockSequence() throws Exception {
        var lock = clips("arquebus_parts");
        JsonObject previous = null;
        for (String action : new String[]{"FIRE", "PREPARE", "POWDER", "WIND", "PRIME", "SET_LOCK", "FIRE"}) {
            var frames = lock.getAsJsonObject(action).getAsJsonArray("frames");
            var first = frames.get(0).getAsJsonObject();
            var last = frames.get(frames.size() - 1).getAsJsonObject();
            if (previous != null) {
                assertEquals(previous.get("holder"), first.get("holder"), action);
                assertEquals(previous.get("pan_lid"), first.get("pan_lid"), action);
            }
            if (action.equals("WIND") || action.equals("POWDER") || action.equals("PRIME")) {
                for (var frame : frames) assertEquals(first.get("holder"), frame.getAsJsonObject().get("holder"));
            }
            if (action.equals("SET_LOCK") || action.equals("PREPARE")) {
                assertNotEquals(first.get("holder"), last.get("holder"));
            }
            previous = last;
        }
    }

    @Test void spannerGrip() throws Exception {
        var pose = clips("arquebus").getAsJsonObject("WIND");
        var parts = clips("arquebus_parts").getAsJsonObject("WIND");
        assertEquals(pose.get("times"), parts.get("times"));
        int visible = 0;
        for (int i = 0; i < pose.getAsJsonArray("frames").size(); i++) {
            var key = parts.getAsJsonArray("frames").get(i).getAsJsonObject().getAsJsonArray("key");
            if (key.get(7).getAsFloat() < .999F) continue;
            var frame = pose.getAsJsonArray("frames").get(i).getAsJsonObject();
            var weapon = frame.getAsJsonArray("weapon");
            var arm = frame.getAsJsonArray("left_arm");
            var handle = rotation(key).transform(new Vector3f(3.44F, .645F, -7.2F)).add(position(key));
            rotation(weapon).transform(handle.mul(weapon.get(7).getAsFloat())).add(position(weapon));
            var palm = rotation(arm).transform(new Vector3f(1, -9, 0)).add(position(arm));
            assertTrue(handle.distance(palm) < 1.15F, "Handle left the fist at frame " + i);
            var grip = frame.getAsJsonArray("tool_grip");
            if (grip.get(7).getAsFloat() == 1) {
                var end = rotation(key).transform(new Vector3f(3.44F, .645F, -6.02F)).add(position(key));
                rotation(weapon).transform(end.mul(weapon.get(7).getAsFloat())).add(position(weapon));
                assertEquals(0, end.distance(position(grip)), .01F, "Grip slid at frame " + i);
                assertTrue(end.distance(palm) < 1.05F, "Lost grip at frame " + i);
            }
            visible++;
        }
        assertTrue(visible > 0);
    }

    @Test void sharedCarryPose() throws Exception {
        var hand = clips("hand_cannon").getAsJsonObject("CARRY").getAsJsonArray("frames").get(0).getAsJsonObject();
        var arquebus = clips("arquebus").getAsJsonObject("CARRY").getAsJsonArray("frames").get(0).getAsJsonObject();
        for (String part : new String[]{"right_arm", "left_arm", "torso", "head", "right_leg", "left_leg"}) {
            assertEquals(hand.get(part), arquebus.get(part), part);
        }
        var weapon = arquebus.getAsJsonArray("weapon");
        var grip = rotation(weapon).transform(new Vector3f(0, -.42F, -4).mul(weapon.get(7).getAsFloat())).add(position(weapon));
        var arm = arquebus.getAsJsonArray("right_arm");
        var palm = rotation(arm).transform(new Vector3f(-1,-9,0)).add(position(arm));
        assertEquals(0, grip.distance(palm), .001F);
    }

    private JsonObject clips(String gun) throws Exception {
        try (var reader = new InputStreamReader(getClass().getResourceAsStream(
                "/assets/siegeworks/firearm/animations/" + gun + ".json"), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    private static Vector3f position(JsonArray part) {
        return new Vector3f(part.get(0).getAsFloat(), part.get(1).getAsFloat(), part.get(2).getAsFloat());
    }

    private static Quaternionf rotation(JsonArray part) {
        return new Quaternionf(part.get(3).getAsFloat(), part.get(4).getAsFloat(),
                part.get(5).getAsFloat(), part.get(6).getAsFloat()).normalize();
    }

    @Test void handCannonGripTransition() throws Exception {
        var clips = clips("hand_cannon");
        var aim = clips.getAsJsonObject("AIM").getAsJsonArray("frames").get(0).getAsJsonObject();
        var fire = clips.getAsJsonObject("FIRE").getAsJsonArray("frames").get(0).getAsJsonObject();
        for (String part : new String[]{"weapon", "right_arm", "left_arm"}) {
            assertEquals(0, position(aim.getAsJsonArray(part)).distance(position(fire.getAsJsonArray(part))), .001F, part);
        }
    }

    @Test void everyPoseHasAConnectedWaist() throws Exception {
        for (String gun : new String[]{"arquebus", "hand_cannon"}) {
            for (var clip : clips(gun).entrySet()) {
                for (var value : clip.getValue().getAsJsonObject().getAsJsonArray("frames")) {
                    var frame = value.getAsJsonObject();
                    var torso = frame.getAsJsonArray("torso");
                    var waist = rotation(torso).transform(new Vector3f(0, -12, 0)).add(position(torso));
                    var hips = position(frame.getAsJsonArray("right_leg"))
                            .add(position(frame.getAsJsonArray("left_leg"))).mul(.5F);
                    assertTrue(waist.distance(hips) < .04F, gun + "/" + clip.getKey() + ": disconnected waist");
                }
            }
        }
    }

    @Test void storedRodShouldersFollowTorso() throws Exception {
        var clips = clips("arquebus");
        for (String action : new String[]{"TAKE_RAMROD", "STOW_RAMROD", "RAM_STORED"}) {
            for (var value : clips.getAsJsonObject(action).getAsJsonArray("frames")) {
                var frame = value.getAsJsonObject();
                var torso = frame.getAsJsonArray("torso");
                for (String arm : new String[]{"left_arm", "right_arm"}) {
                    var offset = new Vector3f(arm.equals("left_arm") ? 5 : -5, -2, 0);
                    var shoulder = rotation(torso).transform(offset).add(position(torso));
                    assertTrue(shoulder.distance(position(frame.getAsJsonArray(arm))) < .34F, action + "/" + arm);
                }
            }
        }
    }

    @Test void ramrodForearmClearance() throws Exception {
        for (String gun : new String[]{"arquebus", "hand_cannon"}) {
            for (String action : gun.equals("arquebus")
                    ? new String[]{"RAM", "RAM_STORED", "TAKE_RAMROD", "STOW_RAMROD"} : new String[]{"RAM"}) {
                checkClearance(gun, action);
            }
        }
    }

    private void checkClearance(String gun, String action) throws Exception {
        var clip = clips(gun).getAsJsonObject(action);
        int index = 0;
        for (var value : clip.getAsJsonArray("frames")) {
            var frame = value.getAsJsonObject();
            var arm = frame.getAsJsonArray("left_arm");
            var rod = frame.getAsJsonArray("ramrod");
            var inverse = rotation(arm).conjugate();
            var tip = inverse.transform(position(rod).sub(position(arm)));
            var axis = inverse.transform(rotation(rod).transform(new Vector3f(0, 0, 1)));
            // Expand the vanilla arm by the shaft radius. Exclude the fist,
            // except when the stored rod slides along the outside of the palm.
            float length = 23.8F * rod.get(7).getAsFloat();
            float radius = .27F * rod.get(7).getAsFloat();
            boolean storedRodClip = action.equals("TAKE_RAMROD") || action.equals("STOW_RAMROD") || action.equals("RAM_STORED");
            float wrist = storedRodClip ? -10F : -7.5F;
            float[] low = {-1-radius, wrist - (storedRodClip ? radius : 0), -2-radius}, high = {3+radius, 2+radius, 2+radius};
            assertFalse(intersects(tip, axis, length, low, high), gun + "/" + action + ": rod intersects forearm at frame " + index);
            if (frame.has("tool_grip") && frame.getAsJsonArray("tool_grip").get(7).getAsFloat() == 1) {
                // Leave an eighth of a pixel for the gap between the shaft and the skin.
                float pad = radius + .125F;
                assertTrue(intersects(tip, axis, length, new float[]{-1-pad, -10-pad, -2-pad},
                        new float[]{3+pad, -7+pad, 2+pad}), action + ": rod left the hand at frame " + index);
            }
            index++;
        }
    }

    private static boolean intersects(Vector3f tip, Vector3f axis, float length, float[] low, float[] high) {
        float lo = 0, hi = length;
        for (int i = 0; i < 3; i++) {
            float origin = tip.get(i), direction = axis.get(i);
            if (Math.abs(direction) < 1e-6F) {
                if (origin < low[i] || origin > high[i]) hi = -1;
            } else {
                float a = (low[i] - origin) / direction, b = (high[i] - origin) / direction;
                lo = Math.max(lo, Math.min(a, b));
                hi = Math.min(hi, Math.max(a, b));
            }
        }
        return hi > lo;
    }
}
