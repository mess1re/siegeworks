package me.mss1r.siegeworks.gameplay.collision;

import me.mss1r.axiomata.collision.StructureTransform;
import me.mss1r.axiomata.collision.system.StructureTerrainCollision;
import me.mss1r.siegeworks.entity.base.AbstractSiegeEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class SiegeTerrainCollision {
    private static final double MAX_FOOTING_RECOVERY = 2.0D / 16.0D;

    private SiegeTerrainCollision() {
    }

    /** Highest shallow block top which already crosses the bottom face of the native wheel box. */
    public static double embeddedFloorTop(AbstractSiegeEntity siege) {
        AABB body = siege.getBoundingBox();
        AABB feet = new AABB(body.minX, body.minY, body.minZ,
                body.maxX, body.minY + MAX_FOOTING_RECOVERY, body.maxZ);
        double top = body.minY;
        for (var shape : siege.level().getBlockCollisions(siege, feet)) {
            for (AABB part : shape.toAabbs()) {
                if (part.minY <= feet.minY && part.maxY <= feet.maxY && part.intersects(feet)) {
                    top = Math.max(top, part.maxY);
                }
            }
        }
        return top;
    }

    public static Vec3 clampMovement(AbstractSiegeEntity siege, Vec3 wanted) {
        if (!siege.usesGeometryTerrainCollision()) {
            return wanted;
        }
        return StructureTerrainCollision.clampMovement(
                siege, wanted, siege.geometryStepHeight(), siege::isTerrainCollisionExcluded);
    }

    public static boolean canOccupy(AbstractSiegeEntity siege, StructureTransform current,
                                    StructureTransform wanted) {
        return !siege.usesGeometryTerrainCollision()
                || StructureTerrainCollision.canOccupy(
                        siege, current, wanted,
                        siege.geometryStepHeight(), siege::isTerrainCollisionExcluded);
    }

    public static void unstick(AbstractSiegeEntity siege) {
        if (siege.usesGeometryTerrainCollision()) {
            StructureTerrainCollision.unstick(
                    siege, siege.geometryStepHeight(), siege::isTerrainCollisionExcluded);
        }
    }
}
