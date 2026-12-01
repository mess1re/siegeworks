package me.mss1r.siegeworks.client.firearm;

import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;
import java.io.InputStreamReader;
import static org.junit.jupiter.api.Assertions.*;

class FirearmAimTest {
    @org.junit.jupiter.api.BeforeEach void loadMeshes() throws Exception {
        var resources=org.mockito.Mockito.mock(net.minecraft.server.packs.resources.ResourceManager.class);
        org.mockito.Mockito.when(resources.getResourceOrThrow(org.mockito.ArgumentMatchers.any())).thenAnswer(call -> {
            net.minecraft.resources.ResourceLocation id=call.getArgument(0);
            var resource=org.mockito.Mockito.mock(net.minecraft.server.packs.resources.Resource.class);
            org.mockito.Mockito.when(resource.openAsReader()).thenAnswer(ignored -> new java.io.BufferedReader(new InputStreamReader(
                    getClass().getResourceAsStream("/assets/"+id.getNamespace()+"/"+id.getPath()),java.nio.charset.StandardCharsets.UTF_8)));
            return resource;
        });
        FirearmMesh.INSTANCE.onResourceManagerReload(resources);
    }

    @Test void firingHandCannonKeepsTheStockInTheMainHand() throws Exception {
        try (var reader = new InputStreamReader(getClass().getResourceAsStream(
                "/assets/siegeworks/firearm/animations/hand_cannon.json"), java.nio.charset.StandardCharsets.UTF_8)) {
            var clips = JsonParser.parseReader(reader).getAsJsonObject();
            var aim = parts(clips.getAsJsonObject("AIM").getAsJsonArray("frames").get(0));
            var gun = aim.get("weapon");
            var arm = aim.get("right_arm");
            var localGrip = new Quaternionf(gun.rotation()).conjugate().transform(
                    arm.rotation().transform(new Vector3f(-1,-9,0)).add(arm.position()).sub(gun.position())).div(gun.scale());
            for (var frame : clips.getAsJsonObject("FIRE").getAsJsonArray("frames")) {
                var shot = FirearmAnimation.anchorMainHand(parts(frame), aim);
                var held = shot.get("weapon");
                var holding = shot.get("right_arm");
                var palm = holding.rotation().transform(new Vector3f(-1,-9,0)).add(holding.position());
                var stock = held.rotation().transform(new Vector3f(localGrip).mul(held.scale())).add(held.position());
                assertEquals(0, palm.distance(stock), .0001, "stock detached during ignition/recoil");
                assertEquals(0, arm.position().distance(holding.position()), .0001, "shoulder detached");
            }
        }
    }

    private static java.util.Map<String, FirearmAnimation.Part> parts(com.google.gson.JsonElement value) {
        var frame = new java.util.HashMap<String, FirearmAnimation.Part>();
        value.getAsJsonObject().entrySet().forEach(e -> {
            var a = e.getValue().getAsJsonArray();
            frame.put(e.getKey(), new FirearmAnimation.Part(point(a), new Quaternionf(
                    a.get(3).getAsFloat(), a.get(4).getAsFloat(), a.get(5).getAsFloat(), a.get(6).getAsFloat()), a.get(7).getAsFloat()));
        });
        return frame;
    }

    private FirearmAim.Stance stance(String gun) throws Exception {
        try (var reader = new InputStreamReader(getClass().getResourceAsStream(
                "/assets/siegeworks/firearm/aim/" + gun + ".json"), java.nio.charset.StandardCharsets.UTF_8)) {
            return FirearmAim.Stance.read(JsonParser.parseReader(reader).getAsJsonObject());
        }
    }

    @Test void aimedPalmsStayOnTheirContactsThroughElevationAndRecoil() throws Exception {
        for (String gun : new String[]{"hand_cannon", "arquebus"}) {
            var stance = stance(gun);
            com.google.gson.JsonObject mesh;
            try(var meshReader=new InputStreamReader(getClass().getResourceAsStream(
                    "/assets/siegeworks/models/firearm/"+gun+".json"),java.nio.charset.StandardCharsets.UTF_8)) {
                mesh=JsonParser.parseReader(meshReader).getAsJsonObject();
            }
            var triangles=new java.util.ArrayList<Vector3f[]>();
            for(var part:mesh.getAsJsonArray("parts"))for(var quad:part.getAsJsonObject().getAsJsonArray("quads")) {
                Vector3f[] vertices=new Vector3f[4];
                for(int i=0;i<4;i++){vertices[i]=point(quad.getAsJsonArray().get(i).getAsJsonArray());}
                if(part.getAsJsonObject().get("name").getAsString().equals(stance.gripPart())) {
                    triangles.add(new Vector3f[]{vertices[0],vertices[1],vertices[2]});
                    triangles.add(new Vector3f[]{vertices[0],vertices[2],vertices[3]});
                }
            }
            try (var reader = new InputStreamReader(getClass().getResourceAsStream(
                    "/assets/siegeworks/firearm/animations/" + gun + ".json"), java.nio.charset.StandardCharsets.UTF_8)) {
                var clips = JsonParser.parseReader(reader).getAsJsonObject();
                for (String action : new String[]{"AIM", "FIRE"}) for (var value : clips.getAsJsonObject(action).getAsJsonArray("frames")) {
                    for (int pitch = -90; pitch <= 90; pitch += 15) for(int yaw:new int[]{-75,0,75}) {
                        var aimed = FirearmAnimation.aim(parts(value), pitch, 0, yaw, 1, stance,gun);
                        var weapon = aimed.get("weapon");
                        for (boolean left : new boolean[]{false,true}) {
                            var arm = aimed.get(left ? "left_arm" : "right_arm");
                            var palm = arm.rotation().transform(new Vector3f(left ? 1 : -1, -FirearmAim.PALM_REACH, stance.palmDepth())).add(arm.position());
                            var local=new Quaternionf(weapon.rotation()).conjugate().transform(
                                    new Vector3f(palm).sub(weapon.position())).div(weapon.scale());
                            boolean onSurface=triangles.stream().anyMatch(triangle -> onTriangle(local,triangle));
                            assertTrue(onSurface,gun+"/"+action+" palm left the stock at "+pitch+": "+local);
                            assertEquals(1, arm.scale(), .00001, "arm dimensions changed");
                            var converted = new Quaternionf(arm.rotation());
                            converted.set(converted.x, -converted.y, -converted.z, converted.w);
                            var euler = FirearmAnimation.modelAngles(converted);
                            var rendered = new Quaternionf().rotationZYX(euler.z, euler.y, euler.x);
                            assertEquals(1, Math.abs(converted.dot(rendered)), .0001, gun + "/" + action + " rendered arm differs at " + pitch);
                        }

                    }
                }
            }
        }
    }

    @Test void lookingUpAndDownDoesNotFlipTheForearms() throws Exception {
        for (String gun : new String[]{"hand_cannon", "arquebus"}) {
            var stance = stance(gun);
            try (var reader = new InputStreamReader(getClass().getResourceAsStream(
                    "/assets/siegeworks/firearm/animations/" + gun + ".json"), java.nio.charset.StandardCharsets.UTF_8)) {
                var clips = JsonParser.parseReader(reader).getAsJsonObject();
                var frame = parts(clips.getAsJsonObject("AIM").getAsJsonArray("frames").get(0));
                var previous = FirearmAnimation.aim(frame, -90, 0, 0, 1, stance, gun);
                for (int pitch = -89; pitch <= 90; pitch++) {
                    var current = FirearmAnimation.aim(frame, pitch, 0, 0, 1, stance, gun);
                    for (String arm : new String[]{"right_arm", "left_arm"}) {
                        float dot = Math.min(1, Math.abs(previous.get(arm).rotation().dot(current.get(arm).rotation())));
                        float degrees = (float)Math.toDegrees(2 * Math.acos(dot));
                        assertTrue(degrees < 20, gun + "/" + arm + " jumps " + degrees + " degrees at pitch " + pitch);
                    }
                    previous = current;
                }
            }
        }
    }

    private static boolean onTriangle(Vector3f point,Vector3f[] triangle) {
        var u=new Vector3f(triangle[1]).sub(triangle[0]);var v=new Vector3f(triangle[2]).sub(triangle[0]);
        var p=new Vector3f(point).sub(triangle[0]);var normal=new Vector3f(u).cross(v);
        float length=normal.length();if(length<1e-7F||Math.abs(normal.dot(p))>length*.003F)return false;
        float uu=u.dot(u),uv=u.dot(v),vv=v.dot(v),pu=p.dot(u),pv=p.dot(v),denominator=uu*vv-uv*uv;
        float a=(vv*pu-uv*pv)/denominator,b=(uu*pv-uv*pu)/denominator;
        return a>=-.001F&&b>=-.001F&&a+b<=1.001F;
    }

    private static Vector3f point(JsonArray a) {
        return new Vector3f(a.get(0).getAsFloat(),a.get(1).getAsFloat(),a.get(2).getAsFloat());
    }
    @Test void barrelFollowsLookWhenHeadAndBodyHaveDifferentYaw() throws Exception {
        for (String gun : new String[]{"hand_cannon", "arquebus"}) {
            try (var reader = new InputStreamReader(getClass().getResourceAsStream(
                    "/assets/siegeworks/firearm/animations/"+gun+".json"), java.nio.charset.StandardCharsets.UTF_8)) {
                var json = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonObject("AIM")
                        .getAsJsonArray("frames").get(0).getAsJsonObject();
                var frame = new java.util.HashMap<String, FirearmAnimation.Part>();
                json.entrySet().forEach(e -> {
                    var a=e.getValue().getAsJsonArray();
                    frame.put(e.getKey(),new FirearmAnimation.Part(point(a),new Quaternionf(
                            a.get(3).getAsFloat(),a.get(4).getAsFloat(),a.get(5).getAsFloat(),a.get(6).getAsFloat()),a.get(7).getAsFloat()));
                });
                var stance=stance(gun);
                for (int body=-180; body<=180; body+=60) for (int offset=-75; offset<=75; offset+=15)
                    for (int pitch=-85; pitch<=85; pitch+=17) {
                        int head=body+offset;
                        var aimed=FirearmAnimation.aim(frame,pitch,head,body,1,stance,gun).get("weapon");
                        var direction=aimed.rotation().transform(new Vector3f(0,0,1));
                        // LivingEntityRenderer's body rotation, model flip and study-space
                        // conversion compose to rotationY(-bodyYaw) in world coordinates.
                        new Quaternionf().rotationY((float)Math.toRadians(-body)).transform(direction);
                        double y=Math.toRadians(head), p=Math.toRadians(pitch);
                        var expected=new Vector3f((float)(-Math.sin(y)*Math.cos(p)),(float)-Math.sin(p),(float)(Math.cos(y)*Math.cos(p)));
                        assertEquals(0,direction.distance(expected),.0001,gun+" body="+body+" head="+head+" pitch="+pitch);
                    }
            }
        }
    }

}
