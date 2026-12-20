package me.mss1r.siegeworks.integration.epicfight;

import me.mss1r.siegeworks.client.firearm.FirearmAnimation.Part;
import me.mss1r.siegeworks.client.firearm.FirearmAnimation;
import me.mss1r.siegeworks.client.firearm.FirearmMesh;
import me.mss1r.siegeworks.gameplay.firearm.FirearmActions;
import me.mss1r.siegeworks.gameplay.firearm.FirearmLoad.Operation;
import me.mss1r.siegeworks.item.FirearmItem;
import me.mss1r.siegeworks.item.PowderFlaskItem;
import me.mss1r.siegeworks.platform.MinecraftVersionCompat;
import me.mss1r.siegeworks.registry.SiegeworksItems;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import yesman.epicfight.api.animation.LivingMotions;
import yesman.epicfight.api.animation.Pose;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/** Poses authored for EF. Contacts are in a right-handed stance, in blocks, with +Z forward. */
final class EpicFirearmMotion {
    private static final Vector3f CANNON_GRIP = new Vector3f(-1.6F, .1F, 1.1F);
    private static final Vector3f ARQUEBUS_GRIP = new Vector3f(-2.66F, -1.4F, -11.1F);
    private static final Vector3f ARQUEBUS_BUTT = new Vector3f(0, -2.52F, -20.15F);
    private static final Vector3f ARQUEBUS_SUPPORT = new Vector3f(2.38F, -3.71F, -4.6F);
    private static final Vector3f CANNON_SUPPORT = new Vector3f(1.0F, -1.9F, 4.8F);
    private static final Vector3f FORE_END = new Vector3f(1.25F, -.4F, 7.5F);
    static final float LOAD_VIEW_FORWARD = .24F;
    static final float LOAD_VIEW_DROP = .13F;
    private static final Map<LivingEntity, Playback> BODY_PLAYBACK = new WeakHashMap<>();
    private static final Map<LivingEntity, Playback> VIEW_PLAYBACK = new WeakHashMap<>();

    private EpicFirearmMotion() {}

    record Frame(Part gun, Vector3f mainGrip, Vector3f support, Prop prop,
                 float turn, float lean, float loading, float relaxedOffhand, boolean showOffhand,
                 float rightWorking) {
        Frame(Part gun, Vector3f mainGrip, Vector3f support, Prop prop,
              float turn, float lean, float loading, float relaxedOffhand, boolean showOffhand) {
            this(gun, mainGrip, support, prop, turn, lean, loading, relaxedOffhand, showOffhand, 0);
        }

        Map<String, Part> equipment() {
            var parts = new HashMap<String, Part>();
            parts.put("weapon", gun);
            if (prop != null) parts.put(prop.name, prop.part);
            return parts;
        }

        ItemStack material() { return prop == null ? ItemStack.EMPTY : prop.material; }
    }

    private record Prop(String name, Part part, ItemStack material) {
        Prop moveWithGun(Part source, Part gun) {
            Quaternionf turn = new Quaternionf(gun.rotation()).mul(new Quaternionf(source.rotation()).conjugate());
            Vector3f position = turn.transform(new Vector3f(part.position()).sub(source.position())).add(gun.position());
            return new Prop(name, new Part(position, turn.mul(part.rotation()), part.scale()), material);
        }

        Prop follow(Vector3f movement) {
            return new Prop(name, new Part(new Vector3f(part.position()).fma(16, movement),
                    part.rotation(), part.scale()), material);
        }
    }

    private static final class Playback {
        FirearmItem weapon;
        String action;
        long start;
        float changed;
        float lastSample;
        ItemStack material = ItemStack.EMPTY;
        Frame previous;
        Frame last;
    }

    private static boolean reloadHandoff(LivingEntity entity, String action, boolean firstPerson) {
        if (!action.isEmpty() || !(entity.getMainHandItem().getItem() instanceof FirearmItem weapon)) return false;
        var playback = (firstPerson ? VIEW_PLAYBACK : BODY_PLAYBACK).get(entity);
        if (playback == null || playback.weapon != weapon || playback.last == null) return false;
        if (EpicFirearmAnimations.actionMotion(playback.action) != LivingMotions.RELOAD
                || playback.action.equals("STOW_RAMROD") || playback.action.equals("TAKE_RAMROD")
                || playback.action.equals("SET_LOCK")) return false;
        var operation = Operation.valueOf(playback.action);
        long elapsed = entity.level().getGameTime() - playback.start;
        int end = FirearmActions.duration(operation, weapon.wheellock());
        return elapsed >= end - 1 && elapsed <= end + 8;
    }

    static Frame sample(LivingEntityPatch<?> patch, Pose base, String action, boolean firstPerson, float partialTick) {
        var entity = patch.getOriginal();
        FirearmItem weapon = (FirearmItem) entity.getMainHandItem().getItem();
        var playback = (firstPerson ? VIEW_PLAYBACK : BODY_PLAYBACK).computeIfAbsent(entity, ignored -> new Playback());
        if (reloadHandoff(entity, action, firstPerson)) {
            var operation = Operation.valueOf(playback.action);
            playback.last = load(weapon, operation, FirearmActions.duration(operation, weapon.wheellock()),
                    firstPerson, playback.material);
            playback.lastSample = entity.tickCount + partialTick;
            return playback.last;
        }
        var tag = MinecraftVersionCompat.customData(entity.getMainHandItem());
        if (action.isEmpty()) action = "CARRY";
        long start = action.equals("CARRY") || action.equals("GUARD") ? 0 : tag.getLong("FirearmActionStart");
        float now = entity.tickCount + partialTick;
        float age = Math.max(0, entity.level().getGameTime() - start + partialTick);
        float shot = tag.contains("FirearmShotAt")
                ? entity.level().getGameTime() - tag.getLong("FirearmShotAt") + partialTick : -1;

        ItemStack material = loadingMaterial(action, entity.getOffhandItem());
        boolean continuous = playback.weapon == weapon && Math.abs(now - playback.lastSample) <= 3;
        if (!continuous || !action.equals(playback.action) || start != playback.start) {
            playback.previous = continuous ? playback.last : null;
            playback.weapon = weapon;
            playback.action = action;
            playback.start = start;
            playback.changed = now;
            playback.material = material.copy();
        } else if (playback.material.isEmpty() && !material.isEmpty()) {
            playback.material = material.copy();
        }
        playback.lastSample = now;

        Frame target = switch (action) {
            case "CARRY" -> carry(entity, weapon, firstPerson, partialTick);
            case "AIM", "FIRE" -> aim(weapon, firstPerson, action.equals("FIRE"), age, shot);
            case "GUARD" -> guard(patch, base, weapon, firstPerson, partialTick);
            default -> load(weapon, Operation.valueOf(action), age, firstPerson, playback.material);
        };
        float duration = switch (action) {
            case "CARRY" -> firstPerson ? 11 : 7;
            case "PREPARE" -> 8;
            case "GUARD", "AIM" -> firstPerson ? 8 : 5;
            case "POWDER" -> playback.previous != null && playback.previous.loading == 0 ? 10 : 5;
            default -> 5;
        };
        float blend = action.equals("FIRE") && weapon.wheellock()
                ? 1 : ease(now - playback.changed, 0, duration);
        Frame result = playback.previous == null || blend == 1 ? target : blend(playback.previous, target, blend, action);
        playback.last = result;
        return result;
    }

    static ItemStack loadingMaterial(String action, ItemStack offhand) {
        return switch (action) {
            case "POWDER" -> offhand.getItem() instanceof PowderFlaskItem ? offhand : ItemStack.EMPTY;
            case "BALL" -> offhand.is(SiegeworksItems.CANNON_BALL.get()) ? offhand : ItemStack.EMPTY;
            default -> ItemStack.EMPTY;
        };
    }

    private static Frame carry(LivingEntity entity, FirearmItem item, boolean view, float partialTick) {
        float gait = Math.min(entity.walkAnimation.speed(partialTick), 1);
        float swing = Mth.cos(entity.walkAnimation.position(partialTick) * .6662F) * gait;
        if (view) return resting(item, swing);
        Vector3f grip = item.wheellock() ? new Vector3f(0, .35F, -2.7F) : new Vector3f(0, .15F, 2);
        Part gun = place(new Vector3f(-.36F, .82F + .027F * swing * swing, .045F + .105F * swing),
                rotation(0, 17 - 5 * swing, 1), grip, scale(item));
        return new Frame(gun, grip, new Vector3f(.37F, .78F, .085F - .18F * swing), null, 0, 0, 0, 1, true);
    }

    private static Frame resting(FirearmItem item, float swing) {
        Vector3f main = mainGrip(item);
        Vector3f grip = new Vector3f(-.39F, 1.12F - .018F * Math.abs(swing), .35F + .06F * swing);
        Part gun = place(grip, rotation(item.wheellock() ? 9 : 6, (item.wheellock() ? -9 : 3) + 7 * swing, -7),
                main, scale(item));
        return new Frame(gun, main, new Vector3f(.46F, .89F, .15F), null, 0, 0, 0, 1, true);
    }

    private static Frame aim(FirearmItem item, boolean firstPerson, boolean firing,
                             float age, float shotAge) {
        boolean wheellock = item.wheellock();
        float recoil = firing && shotAge >= 0 ? ease(shotAge, 1, 2.5F) * (1 - ease(shotAge, 2.5F, 13)) : 0;
        Quaternionf orientation = rotation(0, -recoil * (wheellock ? 7 : 10), recoil * 2);
        Vector3f main = wheellock ? new Vector3f(-1.3F, -2.35F, -9.7F) : mainGrip(item);
        Part gun;
        if (wheellock) {
            // The butt is the pivot, so raising the muzzle or firing keeps it on the shoulder.
            Vector3f shoulder = new Vector3f(-.115F, 1.42F, .015F);
            shoulder.z -= .035F * recoil;
            gun = place(shoulder, orientation, ARQUEBUS_BUTT, scale(item));
        } else {
            Vector3f grip = new Vector3f(firstPerson ? -.21F : -.31F, firstPerson ? 1.40F : 1.39F, .34F);
            grip.z -= .065F * recoil;
            gun = place(grip, orientation, main, scale(item));
        }
        Vector3f support = point(gun, wheellock ? ARQUEBUS_SUPPORT : CANNON_SUPPORT);
        boolean ignite = !wheellock && firing && age < FirearmActions.HAND_CANNON_IGNITION_TICK + 9;
        if (ignite) {
            Vector3f socket = FirearmMesh.INSTANCE.ignitionSocket(item.profile().getPath());
            if (socket != null) {
                float strike = FirearmActions.HAND_CANNON_IGNITION_TICK;
                float reach = ease(age, 0, strike) * (1 - ease(age, strike, strike + 9));
                support.lerp(point(gun, socket).add(.145F, -.055F, -.02F), reach);
            }
        }
        return new Frame(gun, main, support, null, wheellock ? 35 : 17, 5 - 8 * recoil,
                0, 0, ignite);
    }

    static float guardStride(LivingEntity entity, float partialTick) {
        return ease(entity.walkAnimation.speed(partialTick), .25F, 1);
    }

    private static Frame guard(LivingEntityPatch<?> patch, Pose base, FirearmItem item, boolean view, float partialTick) {
        var entity = patch.getOriginal();
        float step = entity.walkAnimation.position(partialTick) * .6662F;
        float stride = Math.min(1, entity.walkAnimation.speed(partialTick));
        float breath = Mth.sin((entity.tickCount + partialTick) * .105F);
        float lift = .007F * breath + .018F * stride * Mth.cos(step * 2);
        // Keep the butt low at the belt and the fore-end just outside the cheek.
        Vector3f lower = new Vector3f(-.127F, .89F + lift, .365F + .017F * stride * Mth.sin(step));
        Vector3f grip = item.wheellock() ? new Vector3f(0, -2.35F, -10.5F) : new Vector3f(0, -.7F, -4);
        Vector3f upper = item.wheellock() ? new Vector3f(.15F, -1.1F, 3.2F) : new Vector3f(.15F, -.53F, 5.1F);
        Quaternionf angle;
        if (view) {
            lower.set(-.31F, 1.03F + lift, .42F);
            angle = rotation(44, -23 + breath * .65F, -10);
        } else {
            // EF leans the whole runner forward. Carry the stock ahead of the chest as the stride opens.
            float run = guardStride(entity, partialTick);
            if (run > 0) {
                var rig = patch.getArmature();
                var right = rig.getBoundTransformFor(base, rig.searchJointByName("Arm_R"));
                var left = rig.getBoundTransformFor(base, rig.searchJointByName("Arm_L"));
                float side = entity.getMainArm() == net.minecraft.world.entity.HumanoidArm.LEFT ? 1 : -1;
                lower.lerp(new Vector3f(side * (right.m30 + left.m30) * .5F - .235F,
                        (right.m31 + left.m31) * .5F - .342F,
                        -(right.m32 + left.m32) * .5F + .36F), run);
            }
            angle = rotation(73 - 4 * run + 3 * stride * Mth.cos(step),
                    -46 + 32 * run + breath * .65F + 2 * run * Mth.sin(2 * step), -8);
        }
        Part gun = place(lower, angle, grip, scale(item));
        return new Frame(gun, grip, point(gun, upper), null, view ? 8 : 18, 1, 0, 0, false);
    }

    private static Frame load(FirearmItem item, Operation operation, float age, boolean view, ItemStack material) {
        boolean arc = item.wheellock();
        float t = Mth.clamp(age / FirearmActions.duration(operation, arc), 0, 1);
        String action = operation.name();
        var clip = FirearmAnimation.INSTANCE.reloadFrame(item.profile().getPath(), action, t);
        if (clip.isEmpty()) return resting(item, 0);

        float lock = switch (operation) {
            case PREPARE -> 1 - ease(t, .44F, 1);
            case WIND -> ease(t, 0, .34F);
            case PRIME -> arc ? 1 : ease(t, 0, .34F);
            case SET_LOCK -> 1;
            default -> 0;
        };
        boolean atLock = !view && arc && (operation == Operation.PREPARE || operation == Operation.WIND
                || operation == Operation.PRIME || operation == Operation.SET_LOCK);
        // At the end of each reach let the shoulder settle a little before the wrist.
        float work = switch (operation) {
            case POWDER -> ease(t, .12F, .36F) - ease(t, .64F, .9F);
            case BALL -> ease(t, .18F, .42F) - ease(t, .58F, .82F);
            case RAM, RAM_STORED -> ease(t, .20F, .40F) - ease(t, .62F, .79F);
            case WIND -> ease(t, .24F, .46F) - .56F * ease(t, .68F, .94F);
            case PRIME -> .44F + .56F * (ease(t, .25F, .42F) - ease(t, .63F, .84F));
            case SET_LOCK -> .44F * (1 - ease(t, .25F, .86F));
            default -> 0;
        };
        float press = 0;
        if (operation == Operation.RAM || operation == Operation.RAM_STORED) {
            press = ease(t, .35F, .42F) - ease(t, .43F, .49F)
                    + ease(t, .50F, .57F) - ease(t, .61F, .70F);
        }
        // A free hand moves with the body. Only the part of the gesture in contact
        // with the stock belongs in weapon space.
        float reach = switch (operation) {
            case PREPARE, SET_LOCK -> clip.get("lock_touch").scale();
            case POWDER -> ease(t, .04F, .31F) - ease(t, .69F, .95F);
            case BALL -> ease(t, .03F, .33F) - ease(t, .63F, .89F);
            case RAM -> ease(t, .005F, .073F) - ease(t, .90F, .996F);
            case RAM_STORED -> ease(t, .005F, .056F) - ease(t, .958F, 1);
            case STOW_RAMROD -> ease(t, 0, .27F) - ease(t, .8F, 1);
            case TAKE_RAMROD -> ease(t, 0, .17F) - ease(t, .73F, 1);
            case WIND -> ease(t, .14F, .35F) - ease(t, .85F, .99F);
            case PRIME -> arc ? 1 : ease(t, .08F, .4F) - ease(t, .77F, 1);
            default -> 0;
        };
        if (!view && arc && (operation == Operation.POWDER || operation == Operation.BALL
                || operation == Operation.RAM || operation == Operation.RAM_STORED)) {
            return planted(operation, t, clip, material, reach, press);
        }
        float lift = switch (operation) {
            case RAM, RAM_STORED -> ease(t, 0, .11F) - ease(t, .15F, .28F)
                    + ease(t, .70F, .82F) - ease(t, .86F, .98F);
            case TAKE_RAMROD -> ease(t, .08F, .52F) - ease(t, .6F, 1);
            case STOW_RAMROD -> ease(t, 0, .36F) - ease(t, .56F, .98F);
            default -> 0;
        };
        Vector3f main, wrist;
        Quaternionf angle;
        if (view) {
            main = arc ? new Vector3f(-.5F, -1.3F, 7.7F) : new Vector3f(-.4F, -.65F, 5.6F);
            main.lerp(arc ? new Vector3f(-.9F, -2.35F, -10.4F) : new Vector3f(-.5F, -.8F, .1F), lock);
            wrist = new Vector3f(-.25F, 1.025F - .03F * lift - .024F * press, .625F)
                    .lerp(new Vector3f(-.21F, 1.30F, .61F), lock);
            angle = rotation(51, -38 + work * 3 + lift * 5, 23).slerp(rotation(40, -8, arc ? 35 : 8), lock);
        } else if (atLock) {
            main = new Vector3f(0, -1.35F, 3.8F);
            wrist = new Vector3f(.245F, 1.07F + .025F * work, .46F);
            angle = rotation(76, -12 + 3 * work, 54);
        } else {
            main = arc ? new Vector3f(-.5F, -1.3F, 6.9F) : new Vector3f(-.4F, -.65F, 5.6F);
            main.lerp(arc ? new Vector3f(-.45F, -1.45F, -3.6F) : new Vector3f(-.5F, -.8F, .1F), lock);
            wrist = new Vector3f(.035F - .05F * lift - .025F * press, .94F - .04F * work - .09F * lift
                    - .025F * press, .37F + .025F * work)
                    .lerp(new Vector3f(-.055F, .965F + .05F * work, .42F), lock);
            // The cannon's pole extends 24 model units behind this hand.
            float incline = arc ? -49 + work * 4 + lift * 12 : -34 + work * 3 + lift * 8;
            angle = rotation(84 - work * 5, incline, 14)
                    .slerp(rotation(63 + 6 * work, -16 + 5 * work, 25), lock);
        }
        Part gun = place(wrist, angle, main, scale(item));
        Part source = clip.get("weapon");
        String name = clip.containsKey("flask") ? "flask" : clip.containsKey("ramrod") ? "ramrod" : "component";
        Part tool = clip.get(name);
        Prop prop = tool == null ? null : new Prop(name, tool, material).moveWithGun(source, gun);
        var hand = FirearmAnimation.contact(clip, action, true);
        Quaternionf turn = new Quaternionf(gun.rotation()).mul(new Quaternionf(source.rotation()).conjugate());
        Vector3f contact = turn.transform(hand.grip().sub(source.position())).add(gun.position()).div(16);
        if (operation == Operation.BALL && prop != null) {
            contact.set(prop.part.position()).div(16);
            if (view) contact.add(.135F, -.095F, .03F);
            else contact.add(.088F, -.06F, .014F);
        }
        if (operation == Operation.RAM_STORED && prop != null) {
            // Keep the palm on the shaft until the last bit of rod slides home.
            Vector3f axis = prop.part.rotation().transform(new Vector3f(0, 0, 1));
            Vector3f end = new Vector3f(prop.part.position()).div(16);
            float along = new Vector3f(contact).sub(end).dot(axis);
            contact.set(end).fma(Mth.clamp(along, 0, 1.5F * prop.part.scale()), axis);
        }
        if (view) {
            if (clip.containsKey("flask")) contact.add(.094F, -.063F, .03F);
            else if (operation == Operation.WIND) contact.add(.115F, -.082F, .04F);
            else if (clip.containsKey("ramrod")) contact.add(.045F, -.026F, 0);
        }

        Vector3f support = view ? new Vector3f(.38F, .88F, .52F) : new Vector3f(.325F, .88F, .225F);
        float arcHeight = 4 * reach * (1 - reach);
        if (!view && (operation == Operation.POWDER || operation == Operation.BALL)) {
            // The straight-arm clip takes the flask through EF's bent elbow.
            // Bring it up in front of the chest before following the muzzle.
            support.lerp(new Vector3f(.43F, 1.37F, .46F), reach);
            support.add(.054F * arcHeight, 0, .11F * arcHeight);
            support.lerp(contact, ease(reach, .59F, 1));
        } else {
            support.lerp(contact, reach);
            support.add(.06F * arcHeight, 0, .095F * arcHeight);
        }
        if (atLock) {
            Vector3f working = new Vector3f(-.37F, .88F, .24F);
            if (operation == Operation.PRIME && prop != null) {
                contact.set(prop.part.position()).div(16);
            }
            working.lerp(contact, reach).add(-.08F * arcHeight, .08F * arcHeight, 0);
            Frame held = new Frame(gun, main, working, prop, -7, 5, 1, 0, false, 1);
            if (lock == 1) return held;
            return blend(planted(operation, t, clip, material, 0, 0), held, lock, action);
        }
        if (prop != null && !(operation == Operation.RAM_STORED || operation == Operation.TAKE_RAMROD && t < .5F
                || operation == Operation.STOW_RAMROD && t > .5F)) {
            prop = prop.follow(new Vector3f(support).sub(contact));
        }
        float torsoTurn = view ? 8 + lock * 15 - lift * 7 : -4 + lock * 14 + lift * 5;
        return new Frame(gun, main, support, prop, torsoTurn + 4 * press,
                3 + 6 * work - lift * 2 + 6 * press, 1, 0, false);
    }

    private static Frame planted(Operation operation, float t, Map<String, Part> clip, ItemStack material,
                                 float reach, float press) {
        Part source = clip.get("weapon");
        Part gun = place(new Vector3f(.14F, .044F, .46F), rotation(-89, -73, 110),
                new Vector3f(0, -2.52F, -20.5F), source.scale());
        Vector3f hand = new Vector3f(-.37F, .88F, .24F);
        Prop prop = null;
        if (operation == Operation.RAM || operation == Operation.RAM_STORED) {
            Part rod = ramrod(gun, hand, t, operation == Operation.RAM_STORED, reach, press);
            prop = new Prop("ramrod", rod, material);
        } else if (operation == Operation.POWDER || operation == Operation.BALL) {
            String name = clip.containsKey("flask") ? "flask" : "component";
            Part tool = clip.get(name);
            if (tool != null) {
                prop = new Prop(name, tool, material).moveWithGun(source, gun);
                Vector3f contact = new Vector3f(prop.part.position()).div(16).add(-.04F, -.05F, -.015F);
                if (name.equals("flask")) {
                    // Hold the neck. The wide base swings above the fist.
                    contact.y -= .035F;
                }
                hand.lerp(new Vector3f(-.59F, 1.52F, .325F), reach);
                hand.lerp(contact, ease(reach, .55F, 1));
                prop = prop.follow(new Vector3f(hand).sub(contact));
            }
        }
        return new Frame(gun, FORE_END, hand, prop, -15, 2 + 5 * press, 1, 0, false, 1);
    }

    private static Part ramrod(Part gun, Vector3f hand, float t, boolean stored, float reach, float press) {
        float phase = Math.min(t, 1 - t);
        float pull = ease(phase, .045F, .143F);
        float flip = ease(phase, .143F, .245F);
        float insert = ease(phase, .25F, .36F);
        float length = 23.8F * gun.scale() / 16;
        Vector3f socket = point(gun, new Vector3f(0, .09F, -3.55F));
        Vector3f muzzle = point(gun, new Vector3f(0, 1.456F, 20.25F));
        Vector3f axis = gun.rotation().transform(new Vector3f(0, 0, 1));
        Vector3f top = new Vector3f(socket).fma(length, axis);
        Vector3f shaft = new Vector3f(socket).fma((length + .04F) * pull, axis);
        if (!stored) {
            shaft.set(hand).fma(-.5F * length, axis).lerp(new Vector3f(top).fma(.04F, axis), pull);
        }
        // Turn about the palm, changing the balance point from one end to the other.
        Quaternionf rotation = new Quaternionf(gun.rotation()).rotateX(Mth.PI * flip);
        float slide = .68F * insert + .18F * press;
        Vector3f tip = new Vector3f(muzzle).fma(.04F - slide, axis);
        Vector3f grip = new Vector3f(top).fma(.12F, axis);
        if (stored) {
            float lift = ease(phase, .045F, .082F) - .65F * ease(phase, .082F, .107F)
                    + .65F * ease(phase, .107F, .143F);
            grip.fma(-.26F * (1 - lift), axis);
        } else {
            grip.lerp(hand, 1 - pull);
        }
        float stroke = .115F - .18F * press - .115F * Mth.sin(insert * Mth.PI);
        grip.lerp(new Vector3f(muzzle).fma(stroke, axis), flip);
        if (flip > 0 && flip < 1) {
            float swing = 4 * flip * (1 - flip);
            grip.add(-.085F * swing, -.075F * swing, .04F * swing);
            shaft.set(grip).sub(rotation.transform(new Vector3f(0, 0, .11F + (length - .22F) * flip)));
        } else if (flip == 1) {
            shaft.set(tip).fma(length, axis);
        }
        hand.lerp(grip, stored ? reach : 1);
        return new Part(shaft.mul(16), rotation, gun.scale());
    }

    private static Frame blend(Frame from, Frame to, float weight, String action) {
        Vector3f grip = new Vector3f(from.mainGrip).lerp(to.mainGrip, weight);
        Vector3f palm = point(from.gun, from.mainGrip).lerp(point(to.gun, to.mainGrip), weight);
        Part gun = place(palm, new Quaternionf(from.gun.rotation()).slerp(to.gun.rotation(), weight),
                grip, to.gun.scale());
        Vector3f support = new Vector3f(from.support).lerp(to.support, weight);
        Prop prop = to.prop;
        if (prop != null) {
            // The first few frames of extraction still belong to the stock.
            if (action.equals("TAKE_RAMROD") || action.equals("RAM_STORED")) {
                prop = prop.moveWithGun(to.gun, gun);
            } else {
                prop = prop.follow(new Vector3f(support).sub(to.support));
            }
        }
        return new Frame(gun, grip,
                support, prop, Mth.lerp(weight, from.turn, to.turn), Mth.lerp(weight, from.lean, to.lean),
                Mth.lerp(weight, from.loading, to.loading),
                Mth.lerp(weight, from.relaxedOffhand, to.relaxedOffhand),
                to.showOffhand && (!action.equals("CARRY") || weight > .9F),
                Mth.lerp(weight, from.rightWorking, to.rightWorking));
    }

    static Vector3f point(Part part, Vector3f local) {
        return part.rotation().transform(new Vector3f(local).mul(part.scale())).add(part.position()).div(16);
    }

    private static Part place(Vector3f contact, Quaternionf angle, Vector3f local, float scale) {
        Vector3f origin = new Vector3f(contact).mul(16).sub(angle.transform(new Vector3f(local).mul(scale)));
        return new Part(origin, angle, scale);
    }

    private static float ease(float value, float from, float to) {
        float progress = Mth.clamp((value - from) / (to - from), 0, 1);
        return progress * progress * (3 - 2 * progress);
    }

    private static Quaternionf rotation(float yaw, float pitch, float roll) {
        return new Quaternionf().rotationYXZ(yaw * Mth.DEG_TO_RAD, pitch * Mth.DEG_TO_RAD, roll * Mth.DEG_TO_RAD);
    }

    static Vector3f mainGrip(FirearmItem item) { return item.wheellock() ? ARQUEBUS_GRIP : CANNON_GRIP; }
    static float scale(FirearmItem item) { return item.wheellock() ? .7F : 1; }
}
