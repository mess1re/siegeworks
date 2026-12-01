package me.mss1r.siegeworks.gameplay.towing;

import net.minecraft.world.phys.Vec3;

public final class NavalCannonRampPath {
    private static final double PIXELS_PER_BLOCK = 16.0D;
    private static final double DECK_LIP = 31.0D;
    private static final double DECK_HEIGHT = 23.0D;
    private static final double RAMP_ANGLE = Math.asin(DECK_HEIGHT / Math.hypot(56.0D, 2.0D))
            - Math.atan2(2.0D, 56.0D);
    private static final double RAMP_END = DECK_LIP + 56.0D * Math.cos(RAMP_ANGLE);
    private static final double RAMP_TOE = 2.0D * Math.cos(RAMP_ANGLE);
    private static final double STAGED_DEPTH = RAMP_END + 23.0D;
    private static final double SECURED_DEPTH = 8.025405401180262D;
    public static final Vec3 DRUM = pixels(30.65D, -25.0D);
    public static final Vec3 GUIDE = pixels(24.15D, 31.15D);
    private static final Pose STAGED = solve(0);
    private static final Pose SECURED = solve(1);
    private static final double INITIAL_CABLE = cableLength(ropeEye(STAGED));

    private NavalCannonRampPath() {
    }

    public static Pose at(double progress) {
        if (progress <= 0) return STAGED;
        if (progress >= 1) return SECURED;
        return solve(progress);
    }

    private static Pose solve(double progress) {
        double depth = STAGED_DEPTH + (SECURED_DEPTH - STAGED_DEPTH) * progress;
        double low = Math.toRadians(-10.0D);
        double high = Math.toRadians(45.0D);
        for (int step = 0; step < 30; step++) {
            double middle = (low + high) * 0.5D;
            double sin = Math.sin(middle);
            double cos = Math.cos(middle);
            double front = support(depth + 3.5D * sin - 10.5D * cos, 3.5D);
            double rear = support(depth + 3.5D * sin + 12.0D * cos, 3.3D);
            if (front - rear > 22.5D * sin) low = middle;
            else high = middle;
        }
        double pitch = (low + high) * 0.5D;
        double sin = Math.sin(pitch);
        double cos = Math.cos(pitch);
        double height = support(depth + 3.5D * sin - 10.5D * cos, 3.5D) - 3.5D * cos - 10.5D * sin;
        return new Pose(height / PIXELS_PER_BLOCK, depth / PIXELS_PER_BLOCK, (float) Math.toDegrees(pitch));
    }

    public static Vec3 ropeEye(Pose pose) {
        return pixels(4.5D, -12.5D).xRot((float) -Math.toRadians(pose.pitch()))
                .add(0.0D, pose.height(), pose.depth());
    }

    public static boolean ropeUsesGuide(Vec3 eye) {
        return eye.z > GUIDE.z && DRUM.lerp(eye, (GUIDE.z - DRUM.z) / (eye.z - DRUM.z)).y < GUIDE.y;
    }

    public static double drawnCable(Pose pose) {
        return INITIAL_CABLE - cableLength(ropeEye(pose));
    }

    public static float wheelRotation(Pose pose, double radiusPixels) {
        return (float) Math.toDegrees((pose.depth() * PIXELS_PER_BLOCK - STAGED_DEPTH) / radiusPixels);
    }

    private static double cableLength(Vec3 eye) {
        return ropeUsesGuide(eye) ? DRUM.distanceTo(GUIDE) + GUIDE.distanceTo(eye) : DRUM.distanceTo(eye);
    }

    private static Vec3 pixels(double height, double depth) {
        return new Vec3(0.0D, height / PIXELS_PER_BLOCK, depth / PIXELS_PER_BLOCK);
    }

    private static double support(double depth, double radius) {
        double fromDeck = Math.max(0.0D, depth - DECK_LIP);
        double deck = fromDeck <= radius
                ? DECK_HEIGHT + Math.sqrt(radius * radius - fromDeck * fromDeck)
                : Double.NEGATIVE_INFINITY;
        double ramp = edgeSupport(depth, radius, DECK_LIP, DECK_HEIGHT, RAMP_END, RAMP_TOE);
        double toe = edgeSupport(depth, radius, RAMP_END - 2.0D * Math.sin(RAMP_ANGLE), 0.0D, RAMP_END, RAMP_TOE);
        return Math.max(Math.max(deck, radius), Math.max(ramp, toe));
    }

    private static double edgeSupport(double center, double radius, double min, double low, double max, double high) {
        double slope = (high - low) / (max - min);
        double point = Math.max(min, Math.min(max, center + radius * slope / Math.hypot(1.0D, slope)));
        double offset = center - point;
        if (Math.abs(offset) > radius) return Double.NEGATIVE_INFINITY;
        return low + slope * (point - min) + Math.sqrt(Math.max(0.0D, radius * radius - offset * offset));
    }

    public record Pose(double height, double depth, float pitch) {
    }
}
