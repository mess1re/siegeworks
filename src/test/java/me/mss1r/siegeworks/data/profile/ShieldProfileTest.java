package me.mss1r.siegeworks.data.profile;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ShieldProfileTest {
    @Test void shieldSwitchIsOptionalAndStrictlyBoolean() {
        var profile = JsonParser.parseString("""
                {"formatVersion":3,"directHit":{"damage":12,"damageType":"axiomata:bolt"}}
                """).getAsJsonObject();
        var hit = profile.getAsJsonObject("directHit");
        assertTrue(ProfileFormat.projectile(profile).isEmpty());
        hit.addProperty("disablesShield", true);
        assertTrue(ProfileFormat.projectile(profile).isEmpty());
        hit.addProperty("disablesShield", false);
        assertTrue(ProfileFormat.projectile(profile).isEmpty());
        hit.addProperty("disablesShield", 1);
        assertTrue(ProfileFormat.projectile(profile).isPresent());
        hit.addProperty("disablesShield", "true");
        assertTrue(ProfileFormat.projectile(profile).isPresent());
    }
}
