package me.mss1r.siegeworks.client.projectile;

import me.mss1r.siegeworks.entity.projectile.AbstractBoltProjectile;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class ClientBoltAttachmentsTest {
    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }
    @AfterEach void clear() { ClientBoltAttachments.clear(); }

    private AbstractBoltProjectile bolt(Level level, int id, int target) {
        var bolt = mock(AbstractBoltProjectile.class);
        when(bolt.level()).thenReturn(level);
        when(bolt.getId()).thenReturn(id);
        when(bolt.getAttachedTargetId()).thenReturn(target);
        when(level.getEntity(id)).thenReturn(bolt);
        return bolt;
    }
    private LivingEntity target(Level level, int id) {
        var target = mock(LivingEntity.class);
        when(target.level()).thenReturn(level);
        when(target.getId()).thenReturn(id);
        return target;
    }
    @Test void followsAttachmentRetargetAndReleaseWithoutWorldSearches() {
        var level = mock(Level.class);
        var bolt = bolt(level, 1, -1);
        var first = target(level, 10);
        var second = target(level, 11);
        ClientBoltAttachments.track(bolt);
        assertTrue(ClientBoltAttachments.forTarget(first).isEmpty());
        when(bolt.getAttachedTargetId()).thenReturn(10);
        ClientBoltAttachments.tick(level);
        assertEquals(java.util.List.of(bolt), ClientBoltAttachments.forTarget(first));
        ClientBoltAttachments.track(bolt);
        assertEquals(1, ClientBoltAttachments.forTarget(first).size());
        when(bolt.getAttachedTargetId()).thenReturn(11);
        ClientBoltAttachments.tick(level);
        assertTrue(ClientBoltAttachments.forTarget(first).isEmpty());
        assertEquals(java.util.List.of(bolt), ClientBoltAttachments.forTarget(second));
        when(bolt.getAttachedTargetId()).thenReturn(-1);
        ClientBoltAttachments.tick(level);
        assertTrue(ClientBoltAttachments.forTarget(second).isEmpty());
    }
    @Test void dropsRemovedAndReplacedBolts() {
        var level = mock(Level.class);
        var first = bolt(level, 1, 10);
        var target = target(level, 10);
        ClientBoltAttachments.track(first);
        when(first.isRemoved()).thenReturn(true);
        ClientBoltAttachments.tick(level);
        assertTrue(ClientBoltAttachments.forTarget(target).isEmpty());
        var replacement = bolt(level, 1, 10);
        ClientBoltAttachments.track(replacement);
        assertEquals(java.util.List.of(replacement), ClientBoltAttachments.forTarget(target));
        when(level.getEntity(1)).thenReturn(null);
        ClientBoltAttachments.tick(level);
        assertTrue(ClientBoltAttachments.forTarget(target).isEmpty());
    }
    @Test void clearsAcrossWorldsAndDisconnect() {
        var oldLevel = mock(Level.class);
        var oldTarget = target(oldLevel, 10);
        ClientBoltAttachments.track(bolt(oldLevel, 1, 10));
        var newLevel = mock(Level.class);
        var newTarget = target(newLevel, 10);
        var current = bolt(newLevel, 1, 10);
        ClientBoltAttachments.track(current);
        ClientBoltAttachments.tick(newLevel);
        assertTrue(ClientBoltAttachments.forTarget(oldTarget).isEmpty());
        assertEquals(java.util.List.of(current), ClientBoltAttachments.forTarget(newTarget));
        ClientBoltAttachments.tick(null);
        assertTrue(ClientBoltAttachments.forTarget(newTarget).isEmpty());
    }
}
