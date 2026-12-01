package me.mss1r.siegeworks.gameplay;

import me.mss1r.siegeworks.entity.siege.NavalCannonElevation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NavalCannonElevationTest {
    @Test
    void quoinFollowsTheAuthoredContactPositions() {
        assertEquals(-2.7107593F, NavalCannonElevation.slideOffset(-2.0F), 0.00001F);
        assertEquals(-1.5567701F, NavalCannonElevation.slideOffset(-1.5194606F), 0.00001F);
        assertEquals(0.0F, NavalCannonElevation.slideOffset(NavalCannonElevation.NEUTRAL), 0.00001F);
        assertEquals(1.5229644F, NavalCannonElevation.slideOffset(5.0F), 0.00001F);
    }

    @Test
    void quoinMovesContinuouslyAndStaysOnTheBed() {
        float previous = NavalCannonElevation.slideOffset(NavalCannonElevation.MINIMUM);
        for (int step = 1; step <= 700; step++) {
            float elevation = NavalCannonElevation.MINIMUM + step / 100.0F;
            float offset = NavalCannonElevation.slideOffset(elevation);
            assertTrue(offset >= previous && offset - previous < 0.03F);
            previous = offset;
        }
        assertEquals(previous, NavalCannonElevation.slideOffset(90.0F));
        assertEquals(NavalCannonElevation.slideOffset(-2.0F), NavalCannonElevation.slideOffset(-90.0F));
    }
}
