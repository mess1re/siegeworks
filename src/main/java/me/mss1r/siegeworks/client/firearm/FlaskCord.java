package me.mss1r.siegeworks.client.firearm;

import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;

final class FlaskCord {
    private static final double ANCHOR_X = -.98, ANCHOR_Y = 1.56;
    private static final double TAB_X = -.46, TAB_Y = 3.54;
    private static final double LENGTH = 2.48;
    private static final int LINKS = 6;
    private static final double STEP = LENGTH / LINKS;

    private record Point(double x, double y) {}

    // Positions are relative to the eyelet, in model pixels. Keep the free end
    // in world axes so turning the wrist doesn't rotate the pendulum with it.
    private static final Point[] REST = cord(TAB_X, TAB_Y);
    static final Map<String, FirearmAnimation.Part> OPEN = Map.copyOf(rig(new Vector3f(-1.78f, -1.72f, 0), 35));
    private final Vector3f end = new Vector3f(), velocity = new Vector3f();
    private final Vector3f lastMotion = new Vector3f();
    private final Vector3d lastAnchor = new Vector3d();
    private final Vector3f returning = new Vector3f();
    private float lastTick = -1;
    private boolean open;
    private float changed, seen = Float.NEGATIVE_INFINITY;
    private long action;
    private Map<String, FirearmAnimation.Part> pose = Map.of();

    Map<String, FirearmAnimation.Part> current(long start) {
        return action == start ? pose : Map.of();
    }

    Map<String, FirearmAnimation.Part> sample(long start, float tick, Matrix3f basis,
                                              Vector3d anchor) {
        return sample(start, tick, tick, basis, anchor);
    }

    Map<String, FirearmAnimation.Part> held(boolean nowOpen, float age, Matrix3f basis, Vector3d anchor) {
        if (age < seen || age - seen > 4) {
            open = nowOpen;
            changed = age - 35;
            lastTick = -1;
        }
        if (open != nowOpen) {
            open = nowOpen;
            changed = age;
            lastTick = open ? 5 : 43;
        }
        seen = age;
        float elapsed = age - changed;
        if (!open && elapsed >= 15) return Map.of();
        float tick = open ? 5 + elapsed : 43 + elapsed;
        return sample(0, tick, open ? Math.min(43, tick) : tick, basis, anchor);
    }

    private Map<String, FirearmAnimation.Part> sample(long start, float tick, float phase,
                                                       Matrix3f basis, Vector3d anchor) {
        if (start == action && tick == lastTick && lastTick != 5 && lastTick != 43) return pose;
        boolean reset = start != action || tick < lastTick || tick - lastTick > 4;
        action = start;
        if (reset) {
            lastTick = 8;
            lastAnchor.set(anchor);
            lastMotion.zero();
        }
        if (phase <= 5 || phase >= 58) {
            lastTick = tick;
            lastAnchor.set(anchor);
            return pose = Map.of();
        }

        var inverse = new Matrix3f(basis).transpose();
        if (tick <= 8 || lastTick <= 8) {
            basis.transform(end.set(.52f, 2.38f, 0));
            basis.transform(velocity.set(-10f, 1.8f, 0));
        }
        float dt = ((phase > 43 ? 43 : tick) - Math.max(lastTick, 8)) / 20;
        if (dt > 0) {
            // Only acceleration should tug on the cord. Constant walking speed
            // and camera translation cancel out in the anchor's moving frame.
            Vector3f motion = anchor.sub(lastAnchor, new Vector3d()).get(new Vector3f()).div(dt);
            if (lastTick > 8 && !reset) {
                Vector3f tug = new Vector3f(lastMotion).sub(motion).mul(.18f);
                if (tug.lengthSquared() > 25) tug.normalize(5);
                velocity.add(tug);
            }
            lastMotion.set(motion);
            int steps = (int) Math.ceil(dt * 120);
            for (int i = 0; i < steps; i++) advance(dt / steps, basis, inverse);
        }
        lastAnchor.set(anchor);
        lastTick = tick;

        tick = phase;
        Vector3f local = inverse.transform(new Vector3f(end));
        if (tick < 8) local.set(.52f, (float) (1.98 + .4 * ease((tick - 5) / 3)), 0);
        if (tick <= 43 || dt > 0) returning.set(local);
        if (tick > 43) {
            local.set(returning);
            // Bring the tab clear of the shoulder before guiding it over the neck.
            local.lerp(new Vector3f(-2.4f, .55f, 0), (float) ease((tick - 43) / 5));
            if (tick >= 48) {
                double a = mix(Math.atan2(.55, 2.4), Math.atan2(2.38, -.52), ease((tick - 48) / 7));
                double r = mix(Math.hypot(.55, 2.4), Math.hypot(.52, 2.38), ease((tick - 48) / 7));
                local.set((float) (-r * Math.cos(a)), (float) (r * Math.sin(a)), 0);
                local.y -= .4f * ease((tick - 55) / 3);
            }
        }
        return pose = rig(local, tick);
    }

    private void advance(float dt, Matrix3f basis, Matrix3f inverse) {
        velocity.y -= 65 * dt;
        velocity.mul(1 / (1 + dt * 5f));
        end.fma(dt, velocity);
        inverse.transform(end);
        inverse.transform(velocity);
        // Keep the tab outside the sloping shoulder. A sideways swing can
        // clear the front or back face and hang alongside it instead.
        float clearance = Math.max(0, 1 - Math.abs(end.z) / 1.45f);
        float edge = Math.max(-1.78f, .52f - Math.max(0, 2.27f - end.y) * .85f * clearance);
        if (end.x > edge) {
            end.x = edge;
            velocity.x = velocity.x > 0 ? -.25f * velocity.x : velocity.x;
        }
        if (end.lengthSquared() < .04f) end.set(-.2f, 0, 0);
        if (end.lengthSquared() > LENGTH * LENGTH) {
            end.normalize((float) LENGTH);
            velocity.fma(-Math.max(0, velocity.dot(end)) / end.lengthSquared(), end);
        }
        basis.transform(end);
        basis.transform(velocity);
    }

    private static Map<String, FirearmAnimation.Part> rig(Vector3f local, float tick) {
        // Bend the slack arc in a plane through both attachments. Rotate the
        // whole arc out of plane, including the tab, so no link stretches.
        double a = mix(Math.atan2(2.38, -.52), 0, ease((tick - 8) / 10));
        if (tick > 43) a = Math.atan2(.55, 2.4) * ease((tick - 43) / 5);
        if (tick < 8 || tick >= 48) a = Math.atan2(local.y, -local.x);
        double x = -local.length() * Math.cos(a), y = local.length() * Math.sin(a);
        Point[] points = cord(ANCHOR_X + x, ANCHOR_Y + y);
        Quaternionf turn = new Quaternionf().rotationTo((float) x, (float) y, 0, local.x, local.y, local.z);
        Map<String, FirearmAnimation.Part> parts = new HashMap<>();
        for (int link = 0; link < LINKS; link++) {
            parts.put("cord_" + (link + 1), move(REST[link], points[link],
                    direction(points, link) - direction(REST, link), turn));
        }
        double angle = -2.75 * ease((tick - 8) / 10) * (1 - ease((tick - 43) / 8));
        parts.put("lid", move(REST[LINKS], points[LINKS], angle, turn));
        return parts;
    }

    // Six equal chords span the slack arc. At full extension the bend goes to zero.
    private static Point[] cord(double x, double y) {
        double dx = x - ANCHOR_X, dy = y - ANCHOR_Y;
        double distance = Math.hypot(dx, dy);
        double lo = 0, hi = Math.PI / LINKS;
        for (int i = 0; i < 24; i++) {
            double mid = (lo + hi) / 2;
            if (STEP * Math.sin(LINKS * mid) > distance * Math.sin(mid)) lo = mid;
            else hi = mid;
        }
        Point[] points = new Point[LINKS + 1];
        points[0] = new Point(ANCHOR_X, ANCHOR_Y);
        for (int i = 0; i < LINKS; i++) {
            double a = Math.atan2(dy, dx) + (LINKS - 1 - 2 * i) * lo;
            points[i+1] = new Point(points[i].x + STEP * Math.cos(a), points[i].y + STEP * Math.sin(a));
        }
        return points;
    }

    private static double direction(Point[] p, int i) {
        return Math.atan2(p[i+1].y - p[i].y, p[i+1].x - p[i].x);
    }

    private static FirearmAnimation.Part move(Point start, Point end, double angle, Quaternionf turn) {
        Quaternionf rotation = new Quaternionf(turn).rotateZ((float) angle);
        Vector3f offset = rotation.transform(new Vector3f((float) -start.x, (float) -start.y, 0));
        Vector3f point = turn.transform(new Vector3f((float) (end.x - ANCHOR_X), (float) (end.y - ANCHOR_Y), 0));
        return new FirearmAnimation.Part(offset.add(point).add((float) ANCHOR_X, (float) ANCHOR_Y, 0), rotation, 1);
    }

    private static double ease(double t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3 - 2 * t);
    }

    private static double mix(double a, double b, double t) {
        return a + (b - a) * t;
    }
}
