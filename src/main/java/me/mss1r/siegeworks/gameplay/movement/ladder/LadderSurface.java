package me.mss1r.siegeworks.gameplay.movement.ladder;

import me.mss1r.siegeworks.entity.siege.SiegeLadderEntity;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

public class LadderSurface {
    public static final double LEVEL_DEGREES = 89.0D;
    static final double WALK_EXTENSION = 4.0D / 16.0D;
    public static final double HALF_THICKNESS = 1.5D / 16.0D;
    private static final double PLATFORM_OFFSET = 0.04D;

    private final SiegeLadderEntity ladder;

    public LadderSurface(SiegeLadderEntity ladder) {
        this.ladder = ladder;
    }

    SiegeLadderEntity ladder() {
        return ladder;
    }

    int gameTick() {
        return ladder.tickCount;
    }

    boolean ready() {
        return ladder.isReadyForAutomatedClimb();
    }

    double ladderLength() {
        return ladder.getLadderLength();
    }

    private boolean upsideDown() {
        return Math.cos(Math.toRadians(ladder.getLeanAngleDegrees())) < 0.0D;
    }

    // A fallen ladder can be climbed from either end. Measure from whichever end is lower.
    public Vec3 climbFoot() {
        return upsideDown() ? topPoint() : ladder.position();
    }

    public double leanAngleRadians() {
        return Math.toRadians(Mth.wrapDegrees(ladder.getLeanAngleDegrees() + (upsideDown() ? 180.0D : 0.0D)));
    }

    public Vec3 topPoint() {
        return pointFrom(ladder.position(), ladderLength(), 0, Math.toRadians(ladder.getLeanAngleDegrees()));
    }

    double platformY(double along) {
        double angle = leanAngleRadians();
        double distance = Mth.clamp(along, 0.0D, ladderLength() + WALK_EXTENSION);
        return climbFoot().y + distance * Math.cos(angle) + Math.sin(angle) * HALF_THICKNESS + PLATFORM_OFFSET;
    }

    Vec3 ladderWorldPoint(double along) {
        return pointFrom(climbFoot(), along, 0, leanAngleRadians());
    }

    Vec3 rungPosition(double along) {
        return pointFrom(climbFoot(), along, HALF_THICKNESS, leanAngleRadians());
    }

    private Vec3 pointFrom(Vec3 origin, double along, double depth, double angle) {
        float yaw = (float) Math.toRadians(ladder.getVisualRotationYInDegrees());
        double forward = along * Math.sin(angle) - depth * Math.cos(angle);
        double height = along * Math.cos(angle) + depth * Math.sin(angle);
        return origin.add(-Math.sin(yaw) * forward, height, Math.cos(yaw) * forward);
    }

    record LocalPosition(double side, double forward) {}

    LocalPosition localPosition(Vec3 position) {
        float yaw = (float) Math.toRadians(ladder.getVisualRotationYInDegrees());
        double sin = Math.sin(yaw);
        double cos = Math.cos(yaw);
        Vec3 foot = climbFoot();
        double dx = position.x - foot.x;
        double dz = position.z - foot.z;
        return new LocalPosition(dx * cos + dz * sin, dz * cos - dx * sin);
    }

    public Vec3 forwardVector() {
        float yaw = (float) Math.toRadians(ladder.getVisualRotationYInDegrees());
        return new Vec3(-Math.sin(yaw), 0.0D, Math.cos(yaw)).normalize();
    }

    public Vec3 rightVector() {
        float yaw = (float) Math.toRadians(ladder.getVisualRotationYInDegrees());
        return new Vec3(Math.cos(yaw), 0.0D, Math.sin(yaw));
    }

    public Vec3 uphillVector() {
        return Math.sin(leanAngleRadians()) < 0 ? forwardVector().scale(-1) : forwardVector();
    }

    float uphillYawDegrees(double angle) {
        float yaw = ladder.getVisualRotationYInDegrees();
        return Math.sin(angle) < 0.0D ? Mth.wrapDegrees(yaw + 180.0F) : yaw;
    }
}
