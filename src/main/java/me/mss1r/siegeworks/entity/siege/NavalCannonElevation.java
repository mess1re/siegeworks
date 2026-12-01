package me.mss1r.siegeworks.entity.siege;

public final class NavalCannonElevation {
    public static final float MINIMUM = -2.0F;
    public static final float MAXIMUM = 5.0F;
    public static final float NEUTRAL = 1.7F;
    private static final double NEUTRAL_SLIDE = 8.307818245178376D;
    private static final double CAP_TIP_HEIGHT = 8.65D;
    private static final double CAP_REAR_HEIGHT = 11.55D;
    private static final double QUOIN_RISE_PER_PIXEL = (CAP_REAR_HEIGHT - CAP_TIP_HEIGHT) / 4.0D;

    private NavalCannonElevation() {
    }

    public static float slideOffset(float elevation) {
        double radians = Math.toRadians(Math.max(MINIMUM, Math.min(elevation, MAXIMUM)));
        double sin = Math.sin(radians);
        double cos = Math.cos(radians);
        BedPoint back = shoeInBed(11.15D, sin, cos);
        if (back.height() <= CAP_REAR_HEIGHT) {
            return (float) (back.forward() - (back.height() - CAP_TIP_HEIGHT) / QUOIN_RISE_PER_PIXEL
                    - NEUTRAL_SLIDE);
        }
        BedPoint front = shoeInBed(8.8D, sin, cos);
        double slope = (back.height() - front.height()) / (back.forward() - front.forward());
        return (float) (front.forward() + (CAP_REAR_HEIGHT - front.height()) / slope
                - 4.0D - NEUTRAL_SLIDE);
    }

    private static BedPoint shoeInBed(double shoeZ, double pitchSin, double pitchCos) {
        double barrelRelativeHeight = 10.375D - 13.3D;
        double barrelRelativeDepth = shoeZ + 9.2D;
        double bedRelativeHeight = 13.3D - 7.1D
                + barrelRelativeHeight * pitchCos - barrelRelativeDepth * pitchSin;
        double bedRelativeDepth = -9.2D - 5.4D
                + barrelRelativeHeight * pitchSin + barrelRelativeDepth * pitchCos;
        double bedAngle = Math.toRadians(-6.5D);
        double bedSin = Math.sin(bedAngle);
        double bedCos = Math.cos(bedAngle);
        return new BedPoint(7.1D + bedRelativeHeight * bedCos - bedRelativeDepth * bedSin,
                5.4D + bedRelativeHeight * bedSin + bedRelativeDepth * bedCos);
    }

    private record BedPoint(double height, double forward) {
    }
}
