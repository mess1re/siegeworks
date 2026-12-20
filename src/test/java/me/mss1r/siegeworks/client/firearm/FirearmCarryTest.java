package me.mss1r.siegeworks.client.firearm;

import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;

class FirearmCarryTest {
    @Test void scaleOnWeaponSwap() {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        var playback = new FirearmAnimation.Playback();
        Object handCannon = new Object(), arquebus = new Object();
        playback.select(handCannon, "carry", 10);
        playback.current = Map.of("weapon", part(0, 0, 0, 1));
        playback.select(arquebus, "carry", 10.1F);
        assertTrue(playback.previous.isEmpty());
        playback.current = Map.of("weapon", part(0, 0, 0, .7F));
        playback.select(arquebus, "aim", 10.2F);
        assertEquals(.7F, playback.previous.get("weapon").scale());
        playback.select(arquebus, "carry", 20);
        assertTrue(playback.previous.isEmpty(), "resuming after another item must not replay an old pose");
    }

    @Test void equipDuringArmSwing() {
        var before = Map.of("left_arm", new FirearmAnimation.Part(new Vector3f(5,22,0),
                new Quaternionf().rotationX(.8F), 1), "weapon", part(-6,13,2,.7F));
        var after = Map.of("left_arm", part(5,22,0,1), "weapon", part(-2,7,5,.7F),
                "ramrod", part(6,13,-6,.7F));
        for (int i = 0; i <= 24; ++i) {
            var frame = FirearmAnimation.transition(before, after, i / 24F, "CARRY");
            var arm = frame.get("left_arm");
            var expected = arm.rotation().transform(new Vector3f(1,-9,-6)).add(arm.position());
            assertEquals(0, expected.distance(frame.get("ramrod").position()), .0001F);
        }
    }

    @Test void rotateAroundFist() {
        var arm = part(5,22,0,1);
        var before = Map.of("left_arm", arm, "ramrod", new FirearmAnimation.Part(
                new Vector3f(6,5,0), new Quaternionf().rotationX(-(float)Math.PI / 2), .7F));
        var after = Map.of("left_arm", arm, "ramrod", part(6,13,-6,.7F));
        for (int i = 0; i <= 24; ++i) {
            var rod = FirearmAnimation.transition(before, after, i / 24F, "CARRY").get("ramrod");
            var axis = rod.rotation().transform(new Vector3f(0,0,1));
            var delta = new Vector3f(6,13,0).sub(rod.position());
            assertEquals(0, delta.cross(axis).length(), .0001F);
        }
    }

    @Test void walkingGrip() {
        var source = Map.of("right_arm", part(-5,22,0,1), "left_arm", part(5,22,0,1),
                "weapon", part(-6,13,2,.7F), "ramrod", part(6,13,-6,1));
        for (float phase = 0; phase < 6.3F; phase += .2F) {
            var result = FirearmAnimation.walk(source, (float)Math.cos(phase)*.5F, -(float)Math.cos(phase));
            for (String[] pair : new String[][]{{"right_arm","weapon"},{"left_arm","ramrod"}}) {
                var arm = result.get(pair[0]); var tool = result.get(pair[1]);
                var local = new Quaternionf(arm.rotation()).conjugate()
                        .transform(new Vector3f(tool.position()).sub(arm.position()));
                assertEquals(0, local.distance(new Vector3f(source.get(pair[1]).position()).sub(source.get(pair[0]).position())), .0001F);
                assertEquals(source.get(pair[1]).scale(), tool.scale());
            }
        }
        assertNotEquals(source.get("left_arm").rotation(), FirearmAnimation.walk(source,.5F,-1).get("left_arm").rotation());
    }

    private static FirearmAnimation.Part part(float x,float y,float z,float scale) {
        return new FirearmAnimation.Part(new Vector3f(x,y,z),new Quaternionf(),scale);
    }
}
