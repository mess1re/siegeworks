package me.mss1r.siegeworks.client.firearm;

import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Shoulder placement and palm contacts for the player's rigid arms. */
final class FirearmAim {
    static final float PALM_REACH = 10;
    private FirearmAim() {}

    record Elevated(float angle, float torsoYaw, Vector3f shoulderOffset) {}

    record Stance(float torsoYaw, float elevationLean, Elevated elevated, String gripPart, Vector3f shoulderOffset,
                  Vector3f weaponShoulder, Vector3f mainGrip, Vector3f supportGrip, float palmDepth) {
        static Stance read(com.google.gson.JsonObject json) {
            var raised = json.getAsJsonObject("elevated");
            var elevated = new Elevated(raised.get("angle").getAsFloat(), raised.get("torso_yaw").getAsFloat(),
                    point(raised, "shoulder_offset"));
            return new Stance(json.get("torso_yaw").getAsFloat(), json.get("elevation_lean").getAsFloat(), elevated,
                    json.get("grip_part").getAsString(), point(json, "shoulder_offset"),
                    point(json, "weapon_shoulder"), point(json, "main_grip"), point(json, "support_grip"),
                    json.get("palm_depth").getAsFloat());
        }

        float elevationWeight(float pitch) {
            float t = Math.min(1, Math.abs(pitch) / elevated.angle());
            return t * t * (3 - 2 * t);
        }

        private static Vector3f point(com.google.gson.JsonObject json, String name) {
            var a = json.getAsJsonArray(name);
            return new Vector3f(a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat());
        }
    }

    /** Preserve the authored forearm roll while swinging its palm onto the stock. */
    static Quaternionf palm(Vector3f delta, Quaternionf reference, float side, float depth) {
        Vector3f from = reference.transform(new Vector3f(side, -PALM_REACH, depth));
        return new Quaternionf().rotationTo(from, delta).mul(reference).normalize();
    }

    /** Intersect the arm reach sphere with the stock surface; keep the shoulder anchor fixed. */
    static Vector3f contact(java.util.List<FirearmMesh.GripSegment> rail, FirearmAnimation.Part weapon,
                           Vector3f shoulder, Vector3f preferred, float radius) {
        Vector3f localShoulder = new org.joml.Quaternionf(weapon.rotation()).conjugate()
                .transform(new Vector3f(shoulder).sub(weapon.position())).div(weapon.scale());
        float localRadius = radius/weapon.scale();
        FirearmMesh.GripSegment bestSegment = null;
        float bestT = 0, bestDistance = Float.POSITIVE_INFINITY;
        for (var segment : rail) {
            Vector3f start = segment.start(), end = segment.end();
            float dx=end.x-start.x, dy=end.y-start.y, dz=end.z-start.z;
            float x=start.x-localShoulder.x, y=start.y-localShoulder.y, z=start.z-localShoulder.z;
            float a=dx*dx+dy*dy+dz*dz, b=x*dx+y*dy+z*dz;
            float discriminant=b*b-a*(x*x+y*y+z*z-localRadius*localRadius);
            if (a < 1e-8F || discriminant < 0) continue;
            float root=(float)Math.sqrt(discriminant);
            for (int i=0;i<2;i++) {
                float t=(-b+(i==0 ? -root : root))/a;
                if (t < -1e-5F || t > 1.00001F) continue;
                t=Math.max(0,Math.min(1,t));
                float px=start.x+t*dx-preferred.x, py=start.y+t*dy-preferred.y, pz=start.z+t*dz-preferred.z;
                float distance=px*px+py*py+pz*pz;
                if (distance < bestDistance) { bestDistance=distance; bestSegment=segment; bestT=t; }
            }
        }
        Vector3f best = bestSegment==null ? new Vector3f(preferred)
                : new Vector3f(bestSegment.start()).lerp(bestSegment.end(),bestT);
        return weapon.rotation().transform(best.mul(weapon.scale())).add(weapon.position());
    }
}
