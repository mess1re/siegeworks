package me.mss1r.siegeworks.client.firearm;

import com.google.gson.JsonParser;
import me.mss1r.siegeworks.client.firearm.FirearmAnimation.Part;
import me.mss1r.siegeworks.platform.MinecraftVersionCompat;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.HashMap;
import java.util.Map;

/** Camera-space weapon placement and wrist attachments, independent of the player skeleton. */
final class FirearmFirstPerson {
    private final Map<String,Map<String,Part>> placements = new HashMap<>();

    void reload(ResourceManager resources) {
        placements.clear();
        for (String gun : new String[]{"arquebus","hand_cannon"}) {
            var id=MinecraftVersionCompat.id("siegeworks","firearm/first_person/"+gun+".json");
            try(var reader=resources.getResourceOrThrow(id).openAsReader()) {
                Map<String,Part> views=new HashMap<>();
                for(var entry:JsonParser.parseReader(reader).getAsJsonObject().entrySet()) {
                    var data=entry.getValue().getAsJsonObject();
                    var p=data.getAsJsonArray("position");
                    var r=data.getAsJsonArray("rotation");
                    views.put(entry.getKey(),new Part(new Vector3f(p.get(0).getAsFloat(),p.get(1).getAsFloat(),p.get(2).getAsFloat()),
                            new Quaternionf().rotationXYZ((float)Math.toRadians(r.get(0).getAsFloat()),
                                    (float)Math.toRadians(r.get(1).getAsFloat()),(float)Math.toRadians(r.get(2).getAsFloat())),1));
                }
                placements.put(gun,Map.copyOf(views));
            } catch(Exception e) {
                me.mss1r.siegeworks.Siegeworks.LOG.error("Cannot load firearm view model {}",id,e);
            }
        }
    }

    Map<String,Part> place(String gun, String view, Map<String,Part> frame, Part reference) {
        var views=placements.get(gun);
        if(views==null)return Map.of();
        // Carry placement describes the fist, so weapons with different authored
        // origins share a hand position without changing their physical scale.
        if (view.equals("ready")) reference = carryReference(frame);
        return place(frame,reference,views.get(view));
    }

    static Part carryReference(Map<String, Part> frame) {
        Part arm = frame.get("right_arm");
        Vector3f grip = arm.rotation().transform(new Vector3f(-1,-9,0)).add(arm.position());
        return new Part(grip, frame.get("weapon").rotation(), 1);
    }

    static Map<String,Part> place(Map<String,Part> frame, Part reference, Part destination) {
        Quaternionf rotation=new Quaternionf(destination.rotation()).mul(new Quaternionf(reference.rotation()).conjugate());
        Map<String,Part> result=new HashMap<>();
        frame.forEach((name,part)->result.put(name,new Part(
                rotation.transform(new Vector3f(part.position()).sub(reference.position())).add(destination.position()),
                new Quaternionf(rotation).mul(part.rotation()),part.scale())));
        return result;
    }

    Map<String,Part> hands(String gun, Map<String,Part> frame, String action, boolean support, float loading) {
        boolean active = !action.equals("CARRY");
        if(frame.isEmpty())return frame;
        Map<String,Part> result=new HashMap<>(frame);
        for(boolean left:new boolean[]{false,true}) {
            String name=left ? "left_arm" : "right_arm";
            var contact = FirearmAnimation.contact(frame, action, left);
            var grip = contact.grip();
            var shaft = contact.shaft();
            var target = contact.target();
            boolean component = contact.component();
            float tool = contact.weight(), roll = contact.roll();
            Part hand = arm(grip, left, active ? shaft : null, tool, active, loading, roll, target);
            if (gun.equals("arquebus") && (!left || support && !component && shaft == null && tool < 1)) {
                Part weapon = frame.get("weapon");
                var weaponToGrip = new org.joml.Matrix4f().rotation(new Quaternionf(hand.rotation()).conjugate())
                        .translate(new Vector3f(weapon.position()).sub(grip))
                        .rotate(weapon.rotation()).scale(weapon.scale());
                float offset = FirearmMesh.INSTANCE.palmOffset(gun, weaponToGrip) * (1 - tool);
                hand = new Part(new Vector3f(hand.position()).add(
                        hand.rotation().transform(new Vector3f(0, 0, offset))), hand.rotation(), hand.scale());
            }
            result.put(name,hand);
        }
        Part left = result.get("left_arm");
        result.put("offhand", new Part(left.rotation().transform(new Vector3f(0, -9, -2.3F)).add(left.position()),
                new Quaternionf(left.rotation()), 1));
        return result;
    }

    private static Part arm(Vector3f grip, boolean left, Vector3f shaft, float tool, boolean active, float loading, float roll, Part target) {
        // The sleeve extends towards the lower edge of the view, not towards a
        // world-space shoulder. Its dimensions and the wrist contact stay fixed.
        Vector3f y = active ? new Vector3f(left ? 1.5F : -1.5F,-1,-1.5F).normalize()
                : new Vector3f(left ? 2 : -2,-1,-1).normalize();
        if (loading > 0) {
            // Lead each sleeve back towards its own side of the camera as the
            // hand moves between the waist and the muzzle.
            var towardsCamera = new Vector3f(left ? 9 : -9, -44, -8).sub(grip).normalize();
            y.lerp(towardsCamera, loading).normalize();
        }
        Vector3f z;
        if (shaft != null && target != null) {
            // The shaft reverses during the flip. Project a fixed palm normal onto
            // its cross section so the hand doesn't swap sides halfway through.
            z = new Vector3f(-.54F, .48F, -.76F);
            z.fma(-z.dot(shaft), shaft);
            if (z.lengthSquared() < 1e-6F) z.set(1, 0, 0).cross(shaft);
            z.normalize();
            y.fma(-y.dot(z), z).normalize();
        } else if(shaft!=null) {
            z=new Vector3f(shaft).cross(y);
            if(z.lengthSquared()<1e-6F)z.set(1,0,0);
            z.normalize();
        } else {
            z=new Vector3f(0,0,1).sub(new Vector3f(y).mul(y.z)).normalize();
        }
        Vector3f x=new Vector3f(y).cross(z).normalize();
        z=new Vector3f(x).cross(y).normalize();
        Quaternionf rotation=new Matrix3f().setColumn(0,x).setColumn(1,y).setColumn(2,z)
                .getNormalizedRotation(new Quaternionf());
        if (shaft == null) rotation.rotateY(roll);
        Vector3f localGrip=new Vector3f(0,-9,shaft!=null ? 2.35F : -2.3F * tool);
        // Keep the key at the top corner of the rotating fist.
        if (target != null && shaft == null)
            localGrip.lerp(new Vector3f(1.44F, -9.94F, -2.22F), target.scale());
        Vector3f position=new Vector3f(grip).sub(rotation.transform(localGrip));
        return new Part(position,rotation,1);
    }
}
