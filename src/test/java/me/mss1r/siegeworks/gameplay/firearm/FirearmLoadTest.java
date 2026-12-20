package me.mss1r.siegeworks.gameplay.firearm;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static me.mss1r.siegeworks.gameplay.firearm.FirearmLoad.Operation.*;

class FirearmLoadTest {
    @Test void arquebusStages() {
        for (var rod : new FirearmLoad.Operation[]{RAM, RAM_STORED}) {
            var load = FirearmLoad.EMPTY;
            for (var next : new FirearmLoad.Operation[]{PREPARE, POWDER, BALL, rod, WIND, PRIME, SET_LOCK, FIRE}) {
                for (var action : FirearmLoad.Operation.values()) {
                    if (action == STOW_RAMROD || action == TAKE_RAMROD) continue;
                    boolean allowed = action == next || (next == rod && (action == RAM || action == RAM_STORED));
                    assertEquals(allowed, load.accepts(action, true), load.charge() + " / " + action);
                }
                load = load.complete(next, true);
            }
            assertEquals(FirearmLoad.EMPTY, load);
        }
    }

    @Test void ignitionRequirements() {
        assertEquals(FirearmLoad.FireRequirement.CHARGE,FirearmLoad.EMPTY.fireRequirement(false,true));
        var charged=reload(FirearmLoad.EMPTY,false).complete(PRIME, false);
        assertEquals(FirearmLoad.FireRequirement.IGNITER,charged.fireRequirement(false,false));
        assertEquals(FirearmLoad.FireRequirement.NONE,charged.fireRequirement(false,true));
        assertEquals(FirearmLoad.FireRequirement.KEY, charged.fireRequirement(true, true));
        assertEquals(FirearmLoad.FireRequirement.NONE, reload(FirearmLoad.EMPTY,true).complete(WIND, true).complete(PRIME, true).complete(SET_LOCK, true).fireRequirement(true, false));
    }

    private static FirearmLoad reload(FirearmLoad load, boolean wheellock) {
        if (wheellock) load = load.complete(PREPARE, true);
        return load.complete(POWDER, wheellock).complete(BALL, wheellock).complete(RAM, wheellock);
    }

    @Test void cannotFirePowderOrAnUnrammedBall() {
        var empty = FirearmLoad.EMPTY;
        assertFalse(empty.accepts(FIRE, false));
        assertFalse(empty.accepts(BALL, false));
        assertFalse(empty.accepts(RAM, false));
        var powder = empty.complete(POWDER, false);
        assertFalse(powder.accepts(FIRE, false));
        assertFalse(powder.accepts(POWDER, false));
        var ball = powder.complete(BALL, false);
        assertFalse(ball.accepts(FIRE, false));
        var rammed = ball.complete(RAM, false);
        assertFalse(rammed.accepts(FIRE, false));
        assertEquals(PRIME, rammed.lockAction(false));
        assertFalse(rammed.accepts(WIND, false));
        var ready = rammed.complete(PRIME, false);
        assertTrue(ready.accepts(FIRE, false));
        assertFalse(ready.accepts(PRIME, false));
        assertFalse(ready.wound());
    }

    @Test void oneUsePerCycle() {
        var ready = reload(FirearmLoad.EMPTY, true);
        assertFalse(ready.accepts(FIRE, true));
        var wound = ready.complete(WIND, true);
        assertFalse(wound.accepts(WIND, true));
        assertFalse(wound.accepts(FIRE, true));
        assertFalse(wound.accepts(PRIME, false));
        var primed = wound.complete(PRIME, true);
        assertFalse(primed.accepts(FIRE, true));
        assertEquals(FirearmLoad.EMPTY, primed.complete(SET_LOCK, true).complete(FIRE, true));
    }

    @Test void rodStoragePreservesProgress() {
        assertFalse(FirearmLoad.EMPTY.accepts(POWDER, true));
        var ball = FirearmLoad.EMPTY.complete(PREPARE, true).complete(POWDER, true).complete(BALL, true);
        var ready = ball.complete(STOW_RAMROD, true).complete(RAM_STORED, true).complete(WIND, true);
        assertEquals(ready, ready.complete(TAKE_RAMROD, true));
        assertFalse(ball.accepts(RAM_STORED, false));
    }

    @Test void handCannonSingleUse() {
        assertFalse(FirearmLoad.EMPTY.accepts(WIND, false));
        var fired = reload(FirearmLoad.EMPTY, false).complete(PRIME, false).complete(FIRE, false);
        assertEquals(FirearmLoad.EMPTY, fired);
        assertThrows(IllegalStateException.class, () -> fired.complete(FIRE, false));
    }
}
