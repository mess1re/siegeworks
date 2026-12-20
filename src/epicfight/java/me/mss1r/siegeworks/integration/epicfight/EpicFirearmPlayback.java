package me.mss1r.siegeworks.integration.epicfight;

import me.mss1r.siegeworks.client.firearm.FirearmAnimation;
import me.mss1r.siegeworks.client.firearm.FirearmAnimation.Part;
import me.mss1r.siegeworks.gameplay.firearm.FirearmActions;
import me.mss1r.siegeworks.gameplay.firearm.FirearmLoad.Operation;
import me.mss1r.siegeworks.integration.epicfight.EpicFirearmRig.Frame;
import me.mss1r.siegeworks.platform.MinecraftVersionCompat;
import me.mss1r.siegeworks.item.PowderFlaskItem;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import yesman.epicfight.api.animation.Pose;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

import static me.mss1r.siegeworks.integration.epicfight.EpicFirearmRig.matrix;

final class EpicFirearmPlayback {
    // Blender markers, in ticks. Each operation has its own server clock.
    private static final Map<String, Integer> ARQUEBUS = Map.of("PREPARE", 0, "POWDER", 24,
            "BALL", 86, "RAM_STORED", 117, "RAM", 117, "WIND", 256, "PRIME", 304, "SET_LOCK", 348);
    private static final Map<String, Integer> HAND_CANNON = Map.of("POWDER", 0, "BALL", 62, "RAM", 116, "PRIME", 266);
    private final boolean wheellock;
    private final Map<String, Integer> markers;
    private final String finalAction;
    private final int ready;

    EpicFirearmPlayback(boolean wheellock) {
        this.wheellock = wheellock;
        markers = wheellock ? ARQUEBUS : HAND_CANNON;
        finalAction = wheellock ? "SET_LOCK" : "PRIME";
        ready = markers.get(finalAction) + FirearmActions.duration(Operation.valueOf(finalAction), wheellock);
    }

    private static final Map<LivingEntity, EpicFirearmPlayback> PLAYING = new WeakHashMap<>();
    private String action = "";
    private long start;
    private float lastTime = -100, changed, duration;
    private Frame last, previous;
    private boolean settling;
    private float reverseFrom, gripTime;
    private float fired = Float.NEGATIVE_INFINITY;
    private ItemStack material = ItemStack.EMPTY;

    static boolean lowering(LivingEntity entity) {
        var playback = PLAYING.get(entity);
        return playback != null && entity.tickCount - playback.lastTime <= 2
                && entity.tickCount - playback.fired < playback.shotDelay() + 30;
    }

    private int shotDelay() {
        return wheellock ? 0 : FirearmActions.HAND_CANNON_SHOT_TICK;
    }

    static Frame sample(LivingEntityPatch<?> patch, Pose base, boolean wheellock, String action, float partialTick) {
        var entity = patch.getOriginal();
        var player = PLAYING.get(entity);
        if (player == null || player.wheellock != wheellock) {
            player = new EpicFirearmPlayback(wheellock);
            PLAYING.put(entity, player);
        }
        long start = MinecraftVersionCompat.customData(entity.getMainHandItem()).getLong("FirearmActionStart");
        return player.frame(patch, base, action, start, partialTick);
    }

    private Frame frame(LivingEntityPatch<?> patch, Pose base, String next, long since, float partial) {
        var entity = patch.getOriginal();
        float now = entity.tickCount + partial;
        long tick = entity.level().getGameTime();
        boolean continuous = last != null && Math.abs(now - lastTime) <= 3;
        boolean wasLoading = markers.containsKey(action);
        // Item use can end a tick before the next stack update arrives.
        if (continuous && wasLoading && next.isEmpty() && !action.equals(finalAction)) {
            long gap = tick - start - FirearmActions.duration(Operation.valueOf(action), wheellock);
            if (gap >= -1 && gap <= 3) {
                next = action;
                since = start;
            }
        }
        boolean loading = markers.containsKey(next);
        int delay = shotDelay();
        if (!continuous || !next.equals(action) || loading && start != since) {
            boolean adjacent = wasLoading && loading && markers.get(next) == markers.get(action)
                    + FirearmActions.duration(Operation.valueOf(action), wheellock);
            boolean raising = next.equals("AIM");
            // Holding use can put us straight into AIM one tick after the last reload pose.
            boolean regrip = continuous && raising && (wasLoading || settling && now - changed < duration);
            boolean interrupted = !wheellock && action.equals("FIRE") && next.equals("GUARD");
            boolean abort = (action.equals("AIM") || interrupted) && next.equals("GUARD");
            reverseFrom = abort && continuous ? Mth.clamp(now - changed - gripTime, 0, 10) : 0;
            gripTime = regrip ? 4 : 0;
            if (!continuous || loading || raising || next.equals("GUARD")) fired = Float.NEGATIVE_INFINITY;
            if (next.equals("FIRE")) {
                fired = now - Mth.clamp(tick - since, 0, delay + 30);
            } else if (continuous && action.equals("AIM") && next.isEmpty()) {
                // A short click can put both the shot and the end of use in the same stack update.
                var data = MinecraftVersionCompat.customData(entity.getMainHandItem());
                long age = tick - data.getLong("FirearmShotAt");
                if (data.contains("FirearmShotAt") && age >= 0 && age <= 3) fired = now - age - delay;
            }
            previous = continuous && !adjacent && (loading || wasLoading || raising || interrupted) ? last : null;
            settling = continuous && action.equals(finalAction) && next.equals("GUARD");
            duration = settling ? 18 : regrip || loading ? 5 : raising || interrupted ? 3 : 10;
            changed = now;
            action = next;
            start = since;
            material = ItemStack.EMPTY;
        }
        lastTime = now;
        Frame target = null;
        boolean left = entity.getMainArm() == HumanoidArm.LEFT;
        float elapsed = now - changed;
        if (loading) {
            if (material.isEmpty()) material = EpicFirearmMotion.loadingMaterial(action, entity.getOffhandItem()).copy();
            int length = FirearmActions.duration(Operation.valueOf(action), wheellock);
            float at = markers.get(action) + Mth.clamp(tick - start + partial, 0, length);
            target = authored(patch, partial, base, left, action, at, material);
        } else if (settling && elapsed < duration) {
            // The lock finishes before the player has lifted the gun back to guard.
            Pose copy = new Pose();
            base.getJointTransformData().forEach((name, transform) -> copy.putJointData(name, transform.copy()));
            previous = authored(patch, partial, copy, left, "GUARD", ready + Math.min(13, elapsed), ItemStack.EMPTY);
        }
        if (!loading) {
            if (action.equals("AIM")) {
                target = EpicFirearmRig.shoulderCycle(patch, base, left, wheellock, Mth.clamp(elapsed - gripTime, 0, 10), partial);
            } else if (now - fired < delay + 30) {
                // A quick release clears FIRE before the shoulder has settled.
                target = EpicFirearmRig.shoulderCycle(patch, base, left, wheellock, 14 + now - fired, partial);
            } else if (action.equals("GUARD")) {
                float stride = EpicFirearmMotion.guardStride(entity, partial);
                if (stride < 1) {
                    Pose still = stride == 0 ? base : new Pose(new HashMap<>(base.getJointTransformData()));
                    float frame = Math.max(0, reverseFrom - elapsed * 1.25F);
                    var standing = EpicFirearmRig.shoulderCycle(patch, still, left, wheellock, frame, partial);
                    target = stride == 0 ? standing : transition(standing,
                            EpicFirearmRig.procedural(patch, base, action, partial, false), stride);
                }
            }
        }
        if (target == null) {
            String pose = action.equals("FIRE") ? "" : action;
            target = EpicFirearmRig.procedural(patch, base, pose, partial, false);
        }
        if (previous != null) {
            float t = settling ? Mth.clamp((elapsed - 10) / (duration - 10), 0, 1)
                    : Mth.clamp(elapsed / duration, 0, 1);
            if (t >= 1) previous = null;
            else target = transition(previous, target, t * t * (3 - 2 * t));
        }
        last = target;
        return target;
    }

    private Frame authored(LivingEntityPatch<?> patch, float partial, Pose base, boolean left, String action, float at, ItemStack material) {
        boolean separateRod = wheellock && action.equals("RAM");
        float seconds = (separateRod ? at - markers.get("RAM") : at) / 20;
        var track = FirearmAnimation.INSTANCE.epicReloadEquipment(
                separateRod ? "arquebus_rod" : wheellock ? "arquebus" : "hand_cannon", seconds);
        if (track.isEmpty()) return null;
        Pose clip = (separateRod ? EpicFirearmAnimations.ARQUEBUS_ROD : wheellock ? EpicFirearmAnimations.ARQUEBUS_RELOAD
                : EpicFirearmAnimations.HAND_CANNON_RELOAD).get().getRawPose(seconds);
        EpicFirearmRig.plantFeet(patch, base, clip, partial);
        EpicFirearmRig.upperBody(patch.getArmature(), base, clip, left);
        Map<String, Part> gear = new HashMap<>();
        gear.put("weapon", track.get("weapon"));
        switch (action) {
            case "RAM_STORED", "RAM" -> gear.put("ramrod", track.get("ramrod"));
            case "WIND" -> gear.put("key", track.get("key"));
            case "BALL" -> gear.put("component", track.get("component"));
            case "PRIME" -> gear.put("flask", track.get("flask"));
            case "POWDER" -> {
                Part flask = track.get("flask");
                if (material.getItem() instanceof PowderFlaskItem) gear.put("flask", flask);
                gear.put("component", flask);
            }
        }
        return new Frame(base, gear, new Vector3f(), false, material);
    }

    static Frame transition(Frame from, Frame to, float t) {
        Part a = from.equipment().get("weapon"), b = to.equipment().get("weapon");
        var gear = new HashMap<>(to.equipment());
        Vector3f start = new Vector3f(a.position()).fma(16, from.offset());
        Vector3f end = new Vector3f(b.position()).fma(16, to.offset());
        Part gun = new Part(start.lerp(end, t), new Quaternionf(a.rotation()).slerp(b.rotation(), t), b.scale());
        gear.put("weapon", gun);
        // Keep the rod with the moving weapon during a handoff.
        Part rod = gear.get("ramrod");
        if (rod != null) {
            Quaternionf delta = new Quaternionf(gun.rotation()).mul(new Quaternionf(b.rotation()).conjugate());
            Vector3f point = delta.transform(new Vector3f(rod.position()).sub(b.position())).add(gun.position());
            gear.put("ramrod", new Part(point, delta.mul(rod.rotation()), rod.scale()));
        }
        return new Frame(Pose.interpolatePose(from.pose(), to.pose(), t), gear, new Vector3f(),
                to.showOffhand() && t > .9F, to.material());
    }
}
