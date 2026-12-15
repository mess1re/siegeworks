package me.mss1r.siegeworks.api;

import java.util.UUID;
import me.mss1r.siegeworks.event.SiegeAccessCheckEvent;
import me.mss1r.siegeworks.gameplay.ownership.SiegeAccess;
import me.mss1r.siegeworks.gameplay.ownership.SiegeRelation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SiegeApiTest {
    @Test void externalSidesWorkWithoutScoreboardTeams() {
        var actor = UUID.randomUUID();
        var owner = UUID.randomUUID();
        SiegeRelations.register((level, a, b) -> actor.equals(a) ? SiegeRelations.Side.FRIENDLY : SiegeRelations.Side.DEFAULT);
        assertEquals(SiegeRelation.OWNER, SiegeAccess.relation(null, actor, null, actor));
        assertEquals(SiegeRelation.FRIENDLY, SiegeAccess.relation(null, actor, null, owner));
        SiegeRelations.register((level, a, b) -> actor.equals(a) ? SiegeRelations.Side.NEUTRAL : SiegeRelations.Side.DEFAULT);
        assertEquals(SiegeRelation.NEUTRAL, SiegeAccess.relation(null, actor, null, owner));
        assertFalse(SiegeRelation.NEUTRAL.sameSide());
        SiegeRelations.register((level, a, b) -> actor.equals(a) ? SiegeRelations.Side.HOSTILE : SiegeRelations.Side.DEFAULT);
        assertEquals(SiegeRelation.HOSTILE, SiegeAccess.relation(null, actor, null, owner));
    }

    @Test void onlyAnExplicitVetoIsFinal() {
        var check = new SiegeAccessCheckEvent(null, null, SiegeAccess.Action.USE, false);
        check.allow();
        assertTrue(check.allowed());
        check.deny();
        check.allow();
        assertFalse(check.allowed());
    }
}
