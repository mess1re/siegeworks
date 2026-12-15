package me.mss1r.siegeworks.data.profile;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class RicochetProfileTest {
    @Test void materialOverrideHasToBeAKnownSurface() {
        var root = JsonParser.parseString("""
                {"formatVersion":3,"impactMaterial":{"ricochetSurface":"wood"}}
                """).getAsJsonObject();
        assertTrue(ProfileFormat.engine(root).isEmpty());
        assertTrue(ProfileFormat.blockMaterial(root).isEmpty());
        var material = root.getAsJsonObject("impactMaterial");
        material.addProperty("ricochetSurface", "none");
        assertTrue(ProfileFormat.blockMaterial(root).isEmpty());
        material.addProperty("ricochetSurface", "metla");
        assertTrue(ProfileFormat.engine(root).isPresent());
        material.addProperty("ricochetSurface", 1);
        assertTrue(ProfileFormat.blockMaterial(root).isPresent());
    }
}
