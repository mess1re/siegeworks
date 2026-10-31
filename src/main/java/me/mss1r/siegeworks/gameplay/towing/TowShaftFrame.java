package me.mss1r.siegeworks.gameplay.towing;

import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/** The two shafts move as one rigid frame about their common attachment to the machine. */
public record TowShaftFrame(Vec3 leftBase, Vec3 rightBase, Vec3 leftTip, Vec3 rightTip) {
    public TowShaftFrame aimAt(Vec3 hitchCenter) {
        Vec3 pivot = leftBase.add(rightBase).scale(.5);
        Vec3 from = leftTip.add(rightTip).scale(.5).subtract(pivot);
        Vec3 to = hitchCenter.subtract(pivot);
        if (from.lengthSqr() < 1E-8 || to.lengthSqr() < 1E-8) return this;
        Quaterniond rotation = new Quaterniond().rotationTo(from.x, from.y, from.z, to.x, to.y, to.z);
        return new TowShaftFrame(rotate(leftBase, pivot, rotation), rotate(rightBase, pivot, rotation),
                rotate(leftTip, pivot, rotation), rotate(rightTip, pivot, rotation));
    }

    private static Vec3 rotate(Vec3 point, Vec3 pivot, Quaterniond rotation) {
        Vector3d offset = new Vector3d(point.x - pivot.x, point.y - pivot.y, point.z - pivot.z).rotate(rotation);
        return pivot.add(offset.x, offset.y, offset.z);
    }
}
