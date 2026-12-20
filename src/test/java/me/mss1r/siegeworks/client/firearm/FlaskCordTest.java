package me.mss1r.siegeworks.client.firearm;

import org.joml.Matrix3f;
import org.joml.Vector3d;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FlaskCordTest {
    @Test void manualLid() {
        var cord = new FlaskCord();
        var basis = new Matrix3f();
        var anchor = new Vector3d();
        assertTrue(cord.held(false, 0, basis, anchor).isEmpty());
        for (int tick = 1; tick <= 150; tick++) {
            var parts = cord.held(true, tick, basis, anchor);
            if (tick > 1) assertTrue(parts.containsKey("lid"));
        }
        assertTrue(cord.held(false, 151, basis, anchor).containsKey("lid"));
        assertTrue(cord.held(false, 166, basis, anchor).isEmpty());
    }

    @Test void tiltedFlask() {
        for (int fps : new int[]{20, 60, 120}) {
            for (Matrix3f basis : new Matrix3f[]{new Matrix3f().rotationZ(1.57f),
                    new Matrix3f().rotationX(1.57f), new Matrix3f().rotationZ(2.4f).scale(1, 1, -1)}) {
                var cord = new FlaskCord();
                var anchor = new Vector3d(30000000, 50, 0);
                Vector3f end = new Vector3f();
                for (int i = 0; i <= 3 * fps; i++) {
                    float tick = 20f * i / fps;
                    var pose = cord.sample(1, tick, basis, anchor);
                    assertSame(pose, cord.current(1));
                    if (tick <= 5 || tick >= 58) {
                        assertTrue(pose.isEmpty());
                        continue;
                    }
                    var lid = pose.get("lid");
                    lid.rotation().transform(end.set(-.46f, 3.54f, 0)).add(lid.position());
                    basis.transform(end.add(.98f, -1.56f, 0));
                    assertTrue(end.length() <= 2.481f);
                    if (tick == 40) assertTrue(end.y < -2.25f, end.toString());
                }
            }
        }
    }

    @Test void movingHand() {
        var cord = new FlaskCord();
        var basis = new Matrix3f().rotationZ(1.57f);
        var anchor = new Vector3d();
        for (int tick = 1; tick <= 30; tick++) cord.sample(1, tick, basis, anchor);
        var moved = cord.sample(1, 31, basis, anchor.add(0, 0, .8));
        assertSame(moved, cord.sample(1, 31, basis, anchor));
        var lid = moved.get("lid");
        assertTrue(lid.rotation().transform(new Vector3f(-.46f, 3.54f, 0)).add(lid.position()).z < 0);
        assertTrue(cord.current(2).isEmpty());
    }
}
