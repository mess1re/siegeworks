package me.mss1r.siegeworks.gameplay.towing;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Shared dimensions of the yoke and an elliptical approximation of the animal's torso. */
public enum DraftHarnessGeometry {
    HORSE(7, 17, -6, 5, 12, 10),
    CAMEL(9.5, 28, -11, 7.5, 14, 13),
    LLAMA(8, 18, -4, 4.5, 8, 8);

    private final Vec3 leftAnchor;
    private final double halfBodyWidth, frontBody, rearBody;

    DraftHarnessGeometry(double x, double y, double z, double halfBodyWidth, double frontBody, double rearBody) {
        this.leftAnchor = new Vec3(-x / 16, y / 16, z / 16);
        this.halfBodyWidth = halfBodyWidth / 16;
        this.frontBody = frontBody / 16;
        this.rearBody = rearBody / 16;
    }

    public Vec3 leftAnchor() { return leftAnchor; }
    public Vec3 rightAnchor() { return new Vec3(-leftAnchor.x, leftAnchor.y, leftAnchor.z); }

    public static DraftHarnessGeometry forMount(LivingEntity mount) {
        if (mount.getType() == EntityType.CAMEL) return CAMEL;
        if (mount.getType() == EntityType.LLAMA || mount.getType() == EntityType.TRADER_LLAMA) return LLAMA;
        return HORSE;
    }

    public static float scale(LivingEntity mount) {
        float breed = mount.getType() == EntityType.DONKEY ? .87F : mount.getType() == EntityType.MULE ? .92F
                : mount.getType() == EntityType.HORSE ? 1.1F : 1;
        return breed * mount.getScale();
    }

    public Vec3 frameAnchor(boolean left, float scale, Vec3 mountOffset) {
        Vec3 anchor = (left ? leftAnchor() : rightAnchor()).scale(scale);
        return new Vec3(-anchor.x, anchor.y, -mountOffset.z - anchor.z);
    }

    public TowShaftFrame frame(TowingProfile profile, float scale) {
        return new TowShaftFrame(profile.shafts().leftBase(), profile.shafts().rightBase(),
                frameAnchor(true, scale, profile.mountOffset()), frameAnchor(false, scale, profile.mountOffset()));
    }

    public double maximumYaw(TowingProfile profile, float scale) {
        var shafts = profile.shafts();
        Vec3 base = shafts.leftBase();
        Vec3 tip = frameAnchor(true, scale, profile.mountOffset());
        double slope = (tip.x - base.x) / (tip.z - base.z);
        double boundary = base.x - slope * base.z - TowShaftFrame.WIDTH * .5 * Math.sqrt(1 + slope * slope);
        double lo = 0, hi = Math.PI / 2;
        for (int i = 0; i < 24; i++) {
            double angle = (lo + hi) * .5;
            double c = Math.cos(angle), s = Math.sin(angle);
            double halfLength = (frontBody + rearBody) * .5 * scale;
            double center = (frontBody - rearBody) * .5 * scale;
            boolean fits = true;
            for (int side : new int[]{-1, 1}) {
                double across = side * c - slope * s;
                double along = -side * s - slope * c;
                double extent = Math.hypot(halfBodyWidth * scale * across, halfLength * along);
                double projection = -side * center * s - slope * (-profile.mountOffset().z + center * c);
                fits &= projection + extent <= boundary;
            }
            if (fits) lo = angle; else hi = angle;
        }
        return Math.toDegrees(lo);
    }
}
