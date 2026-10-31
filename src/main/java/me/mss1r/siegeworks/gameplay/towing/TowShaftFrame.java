package me.mss1r.siegeworks.gameplay.towing;

import net.minecraft.world.phys.Vec3;

/** The shaft roots stay on the carriage; the frame can pitch with changes in ground height. */
public record TowShaftFrame(Vec3 leftBase, Vec3 rightBase, Vec3 leftTip, Vec3 rightTip) {
    public static final double WIDTH = 1.5 / 16;

    public TowShaftFrame pitched(double angle) {
        Vec3 hinge = leftBase.add(rightBase).scale(.5);
        return new TowShaftFrame(leftBase, rightBase, point(leftTip, hinge, angle), point(rightTip, hinge, angle));
    }

    public static Vec3 point(Vec3 rest, Vec3 hinge, double angle) {
        Vec3 p = rest.subtract(hinge);
        double c = Math.cos(angle), s = Math.sin(angle);
        return hinge.add(p.x, p.y * c + p.z * s, p.z * c - p.y * s);
    }
}
