package me.mss1r.siegeworks.gameplay.towing;

import java.util.List;
import java.util.function.UnaryOperator;
import me.mss1r.axiomata.collision.CollisionGroup;
import me.mss1r.axiomata.collision.CollisionPart;
import me.mss1r.axiomata.collision.CollisionPose;
import me.mss1r.axiomata.collision.CollisionShape;
import me.mss1r.axiomata.collision.Rotation3;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public record TowShafts(TowShafts.Beam left, TowShafts.Beam right) {
    public static final double HALF_WIDTH = 1.0D / 16.0D;
    private static final double TIP_PAST_SOCKET = 3.0D / 16.0D;

    public record Pair(Vec3 left, Vec3 right) {
        public Pair map(UnaryOperator<Vec3> transform) {
            return new Pair(transform.apply(left), transform.apply(right));
        }
    }

    /** A model may face either end of its team. Match sides in the same coordinate frame. */
    public static TowShafts between(Pair roots, Pair sockets) {
        boolean reversed = roots.right.subtract(roots.left).dot(sockets.right.subtract(sockets.left)) < 0;
        return new TowShafts(throughSocket(roots.left, reversed ? sockets.right : sockets.left),
                throughSocket(roots.right, reversed ? sockets.left : sockets.right));
    }

    private static Beam throughSocket(Vec3 root, Vec3 socket) {
        Vec3 direction = socket.subtract(root).normalize();
        return new Beam(root, socket.add(direction.scale(TIP_PAST_SOCKET)));
    }

    public record Beam(Vec3 start, Vec3 end) {
        public double length() {
            return start.distanceTo(end);
        }

        public CollisionGroup collision(String name) {
            Vec3 axis = end.subtract(start).normalize();
            float yaw = (float) Math.atan2(axis.x, axis.z);
            float pitch = (float) -Math.atan2(axis.y, axis.horizontalDistance());
            Rotation3 rotation = Rotation3.aroundY(yaw).multiply(Rotation3.aroundX(pitch));
            AABB timber = new AABB(-HALF_WIDTH, -HALF_WIDTH, 0, HALF_WIDTH, HALF_WIDTH, length());
            return new CollisionGroup(name, new CollisionShape(Vec3.ZERO,
                    List.of(CollisionPart.axisAligned(timber))), new CollisionPose(rotation, start));
        }
    }
}
