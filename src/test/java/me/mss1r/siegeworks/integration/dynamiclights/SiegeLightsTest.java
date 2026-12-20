package me.mss1r.siegeworks.integration.dynamiclights;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SiegeLightsTest {
    @Test
    void steadyVolley() {
        for (var effect : new SiegeLights.Effect[]{SiegeLights.Effect.VOLLEY, SiegeLights.Effect.VOLLEY_FRONT}) {
            var light = new SiegeLights.Point(null, Vec3.ZERO, effect, null);
            int last = light.brightness;
            for (int tick = 0; tick < 120; tick++) {
                if (tick % 2 == 0) light.refresh(Vec3.ZERO);
                assertTrue(light.advance());
                assertTrue(light.brightness >= last && light.brightness <= last + 2);
                last = light.brightness;
            }
            assertEquals(effect.levels[0], last);
            while (light.advance()) {
                assertTrue(light.brightness <= last && light.brightness >= last - 2);
                last = light.brightness;
            }
            assertTrue(last <= 2);
        }
    }
}
