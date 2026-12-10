package me.mss1r.siegeworks.client.audio;

import me.mss1r.siegeworks.entity.projectile.CannonProjectile;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.LivingEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import static org.mockito.Mockito.*;

class ProjectileFlightSoundControllerTest {
    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }
    @AfterEach void clear() { ProjectileFlightSoundController.clear(); }

    @Test void idleTickDoesNotEnumerateWorldEntities() {
        var level = mock(ClientLevel.class);
        var client = mock(Minecraft.class);
        client.level = level;
        ProjectileFlightSoundController.track(mock(LivingEntity.class));
        ProjectileFlightSoundController.tick(client);
        verifyNoInteractions(level);
    }

    @Test void unloadedProjectileIsRetiredWithoutRepeatedLookups() {
        var level = mock(ClientLevel.class);
        var client = mock(Minecraft.class);
        client.level = level;
        var projectile = mock(CannonProjectile.class);
        when(projectile.level()).thenReturn(level);
        when(projectile.getId()).thenReturn(41);
        when(level.getEntity(41)).thenReturn(projectile);
        ProjectileFlightSoundController.track(projectile);
        ProjectileFlightSoundController.tick(client);
        verify(level).getEntity(41);
        when(projectile.isRemoved()).thenReturn(true);
        clearInvocations(level);
        ProjectileFlightSoundController.tick(client);
        ProjectileFlightSoundController.tick(client);
        verifyNoInteractions(level);
    }

    @Test void worldSwitchAndDisconnectDropOldCandidates() {
        var oldLevel = mock(ClientLevel.class);
        var client = mock(Minecraft.class);
        client.level = oldLevel;
        var projectile = mock(CannonProjectile.class);
        when(projectile.level()).thenReturn(oldLevel);
        ProjectileFlightSoundController.track(projectile);
        client.level = mock(ClientLevel.class);
        ProjectileFlightSoundController.tick(client);
        verifyNoInteractions(oldLevel);
        verifyNoInteractions(client.level);
        client.level = null;
        ProjectileFlightSoundController.tick(client);
    }
}
