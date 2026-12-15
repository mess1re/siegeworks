package me.mss1r.siegeworks.gameplay.movement;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import me.mss1r.siegeworks.entity.base.AbstractSiegeEntity;
import me.mss1r.siegeworks.gameplay.crew.SiegePassengerPhysics;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MountCollisionProbeTest {
    @BeforeAll static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test void horseFootingAtLedge() {
        var level = mock(Level.class);
        var siege = mock(AbstractSiegeEntity.class);
        var horse = new Horse(EntityType.HORSE, level);
        horse.setPos(0, 2, 0);
        when(siege.geometryStepHeight()).thenReturn(1.0F);
        var ledge = List.of(new AABB(-1, 1, -1, 1, 2, 1));

        assertEquals(2, SiegePassengerPhysics.mountFooting(siege, horse, Vec3.ZERO, ledge).y, 1E-8);
        var pastEdge = new Vec3(2, 0, 0);
        assertTrue(SiegePassengerPhysics.mountFooting(siege, horse, pastEdge, ledge).y < 2);
    }

    @Test void oneScanPerMove() {
        Level level = mock(Level.class);
        var siege = mock(AbstractSiegeEntity.class);
        var horse = new Horse(EntityType.HORSE, level);
        horse.setPos(0, 0, 0);
        when(siege.getTowingMounts()).thenReturn(List.of(horse));
        when(siege.position()).thenReturn(Vec3.ZERO);
        when(siege.geometryStepHeight()).thenReturn(1.0F);
        when(siege.getPassengerOffset(horse)).thenReturn(Vec3.ZERO);
        VoxelShape floor = Shapes.box(-10, -1, -10, 10, 0, 10);
        VoxelShape wall = Shapes.box(horse.getBbWidth() * .5D + .15D, 0, -10, horse.getBbWidth() * .5D + 1.15D, 3, 10);
        var blocks = new AtomicReference<>(List.of(floor, wall));
        when(level.getBlockCollisions(eq(horse), any(AABB.class))).thenAnswer(call -> blocks.get());

        Vec3 sliding = SiegeMovementPhysics.clampForMounts(siege, new Vec3(1, 0, 1));
        assertEquals(0.0D, sliding.x, 1E-8);
        assertEquals(1.0D, sliding.z, 1E-8);
        verify(level, times(1)).getBlockCollisions(eq(horse), any(AABB.class));

        blocks.set(List.of(floor));
        Vec3 free = SiegeMovementPhysics.clampForMounts(siege, new Vec3(1, 0, 1));
        assertEquals(1.0D, free.x, 1E-8);
        assertEquals(1.0D, free.z, 1E-8);
        verify(level, times(2)).getBlockCollisions(eq(horse), any(AABB.class));
    }
}
