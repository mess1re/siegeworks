package me.mss1r.siegeworks.client.firearm;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import me.mss1r.siegeworks.item.FirearmItem;
import me.mss1r.siegeworks.item.PowderFlaskItem;
import me.mss1r.siegeworks.item.RoundShotItem;
import me.mss1r.siegeworks.gameplay.ammunition.RoundShotSize;
import me.mss1r.siegeworks.gameplay.firearm.FirearmActions;
import me.mss1r.siegeworks.gameplay.firearm.FirearmStack;
import me.mss1r.siegeworks.gameplay.firearm.FirearmLoad;
import me.mss1r.siegeworks.registry.SiegeworksItems;
import me.mss1r.siegeworks.platform.MinecraftVersionCompat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.*;

/** Rigid transforms exported from the reviewed poses; player skin and armor remain vanilla. */
public final class FirearmAnimation implements ResourceManagerReloadListener {
    public static final FirearmAnimation INSTANCE = new FirearmAnimation();
    public record Part(Vector3f position, Quaternionf rotation, float scale) {
        Part blend(Part to, float weight) {
            return new Part(new Vector3f(position).lerp(to.position, weight),
                    new Quaternionf(rotation).slerp(to.rotation, weight), Mth.lerp(weight, scale, to.scale));
        }
    }
    private record Clip(float[] times, List<Map<String, Part>> frames) {
        float duration() {
            return times[times.length - 1];
        }

        Map<String, Part> sample(float seconds) {
            int index = Arrays.binarySearch(times, seconds);
            if (index >= 0) return frames.get(index);
            int next = -index - 1;
            if (next == 0) return frames.get(0);
            if (next >= times.length) return frames.get(frames.size()-1);
            var from = frames.get(next - 1);
            var to = frames.get(next);
            float weight = (seconds - times[next - 1]) / (times[next] - times[next - 1]);
            if (to.containsKey("weapon")) return blend(from, to, weight);
            Map<String, Part> parts = new HashMap<>();
            to.forEach((name, part) -> parts.put(name, from.get(name).blend(part, weight)));
            return parts;
        }
    }
    static final class Playback {
        Object weapon;
        String key = "";
        float changed, lastSample = Float.NEGATIVE_INFINITY;
        Map<String, Part> previous = Map.of(), current = Map.of();
        Map<String, Part> posedFrame = Map.of();
        int posedTick = -1;
        ItemStack material = ItemStack.EMPTY;
        float previousLoading, currentLoading;
        float aimStep;
        boolean plantedForReload;
        float holdUntil = Float.NEGATIVE_INFINITY;

        void select(Object weapon, String key, float age) {
            boolean continuous = this.weapon == weapon && age >= lastSample && age - lastSample <= 2;
            if (!continuous) holdUntil = Float.NEGATIVE_INFINITY;
            if (!continuous || !key.equals(this.key)) {
                previous = continuous ? current : Map.of();
                previousLoading = currentLoading;
                this.weapon = weapon;
                this.key = key;
                changed = age;
            }
            lastSample = age;
        }
    }
    private final Map<String, Map<String, Clip>> models = new HashMap<>();
    private final Map<LivingEntity, FlaskCord> cords = new WeakHashMap<>();
    private final Map<LivingEntity, Playback> playing = new WeakHashMap<>();
    private final Map<LivingEntity, Playback> firstPersonPlaying = new WeakHashMap<>();
    private final FirearmFirstPerson firstPerson = new FirearmFirstPerson();
    private final Map<String, FirearmAim.Stance> stances = new HashMap<>();
    private net.minecraft.client.model.PlayerModel<LivingEntity> wideModel, slimModel;

    private Map<String, Clip> mechanism = Map.of();

    private final Map<String, Clip> epicReloads = new HashMap<>();

    public Map<String, Part> epicReloadEquipment(String model, float seconds) {
        Clip epicReload = epicReloads.get(model);
        return epicReload == null ? Map.of() : epicReload.sample(seconds);
    }

    private static Map<String, Clip> readClips(java.io.Reader reader) {
        Map<String, Clip> clips = new HashMap<>();
        for (var entry : JsonParser.parseReader(reader).getAsJsonObject().entrySet()) {
            var json = entry.getValue().getAsJsonObject();
            float[] times = new float[json.getAsJsonArray("times").size()];
            for (int i=0;i<times.length;i++) times[i]=json.getAsJsonArray("times").get(i).getAsFloat();
            List<Map<String, Part>> frames = new ArrayList<>();
            for (var frame : json.getAsJsonArray("frames")) {
                Map<String, Part> parts = new HashMap<>();
                for (var p : frame.getAsJsonObject().entrySet()) {
                    var a = p.getValue().getAsJsonArray();
                    parts.put(p.getKey(), new Part(new Vector3f(a.get(0).getAsFloat(),a.get(1).getAsFloat(),a.get(2).getAsFloat()),
                            new Quaternionf(a.get(3).getAsFloat(),a.get(4).getAsFloat(),a.get(5).getAsFloat(),a.get(6).getAsFloat()).normalize(),a.get(7).getAsFloat()));
                }
                frames.add(Map.copyOf(parts));
            }
            clips.put(entry.getKey(), new Clip(times,List.copyOf(frames)));
        }
        return Map.copyOf(clips);
    }

    @Override public void onResourceManagerReload(ResourceManager resources) {
        mechanism = Map.of(); models.clear(); cords.clear(); stances.clear(); playing.clear(); firstPersonPlaying.clear(); wideModel=null; slimModel=null;
        firstPerson.reload(resources);
        epicReloads.clear();
        for (String gun : List.of("hand_cannon", "arquebus")) {
            if (dev.architectury.platform.Platform.isModLoaded("epicfight")) {
                var gear = MinecraftVersionCompat.id("siegeworks", "firearm/animations/" + gun + "_ef.json");
                try (var reader = resources.getResourceOrThrow(gear).openAsReader()) {
                    var clips = readClips(reader);
                    epicReloads.put(gun, Objects.requireNonNull(clips.get("RELOAD")));
                    if (clips.containsKey("RAM")) epicReloads.put(gun + "_rod", clips.get("RAM"));
                } catch (Exception e) {
                    me.mss1r.siegeworks.Siegeworks.LOG.error("Cannot load {}", gear, e);
                }
            }
            var id = MinecraftVersionCompat.id("siegeworks", "firearm/animations/"+gun+".json");
            try (var reader = resources.getResourceOrThrow(id).openAsReader()) {
                var clips = readClips(reader);
                if (gun.equals("arquebus")) {
                    var parts = MinecraftVersionCompat.id("siegeworks", "firearm/animations/arquebus_parts.json");
                    try (var local = resources.getResourceOrThrow(parts).openAsReader()) {
                        mechanism = readClips(local);
                    }
                }
                try (var stance = resources.getResourceOrThrow(MinecraftVersionCompat.id("siegeworks",
                        "firearm/aim/" + gun + ".json")).openAsReader()) {
                    stances.put(gun, FirearmAim.Stance.read(JsonParser.parseReader(stance).getAsJsonObject()));
                }
                models.put(gun, clips);
            } catch (Exception e) { me.mss1r.siegeworks.Siegeworks.LOG.error("Cannot load firearm animation {}",id,e); }
        }
    }

    public static boolean holds(LivingEntity entity) {
        return entity.getMainHandItem().getItem() instanceof FirearmItem && !entity.isSwimming() && !entity.isFallFlying()
                && !(entity.isUsingItem() && entity.getUsedItemHand() == InteractionHand.OFF_HAND)
                && !me.mss1r.siegeworks.gameplay.ladder.LadderCarry.isCarrying(entity);
    }

    public void discardInactivePlayback() {
        playing.entrySet().removeIf(e -> !holds(e.getKey()) || e.getKey().getMainHandItem().getItem() != e.getValue().weapon);
        firstPersonPlaying.entrySet().removeIf(e -> !holds(e.getKey()) || e.getKey().getMainHandItem().getItem() != e.getValue().weapon);
    }

    private Map<String, Part> sample(LivingEntity entity, float age, boolean firstPerson) {
        float partial = age - entity.tickCount;
        float bodyYaw = FirearmClient.renderedBodyYaw(entity, partial,
                Mth.rotLerp(partial, entity.yBodyRotO, entity.yBodyRot));
        float headYaw = Mth.rotLerp(partial, entity.yHeadRotO, entity.yHeadRot);
        return sample(entity, age, firstPerson, entity.getViewXRot(partial), Mth.wrapDegrees(bodyYaw - headYaw));
    }

    private Map<String, Part> sample(LivingEntity entity, float age, boolean firstPerson, float pitch, float aimYaw) {
        FirearmItem gun = (FirearmItem) entity.getMainHandItem().getItem();
        var clips = models.get(gun.profile().getPath());
        if (clips == null) return Map.of();
        var tag = MinecraftVersionCompat.customData(entity.getMainHandItem());
        String action = entity.isUsingItem() ? tag.getString("FirearmAction") : "CARRY";
        if (!clips.containsKey(action)) action = "CARRY";
        long start = tag.getLong("FirearmActionStart");
        var playback = (firstPerson ? firstPersonPlaying : playing).computeIfAbsent(entity, ignored -> new Playback());
        String key = gun.profile()+"/"+action+"/"+(action.equals("CARRY") ? 0 : start);
        if (action.equals("CARRY")) key += "/" + entity.getOffhandItem().getItem();
        boolean actionChanged = !key.equals(playback.key);
        float dt = age - playback.lastSample;
        boolean resetStep = playback.weapon != gun || dt < 0 || dt > 2;
        playback.select(gun, key, age);
        if (actionChanged) playback.material = entity.getOffhandItem().copy();
        float seconds = (entity.level().getGameTime()-start + (age-entity.tickCount))/20F;
        boolean handCannonShot = action.equals("FIRE") && !gun.wheellock();
        float clipSeconds = handCannonShot ? handCannonFireClipTime(seconds) : seconds;
        if (action.equals("FIRE")) {
            clipSeconds = recoilClipTime(clipSeconds, handCannonShot ? 1F : 0F, handCannonShot ? .10F : .125F);
        }
        Clip clip = clips.get(action);
        boolean loading = switch (action) {
            case "PREPARE", "SET_LOCK", "POWDER", "BALL", "RAM", "RAM_STORED", "TAKE_RAMROD", "STOW_RAMROD", "WIND", "PRIME" -> true;
            default -> false;
        };
        if (loading) {
            var operation = FirearmLoad.Operation.valueOf(action);
            int duration = FirearmActions.duration(operation, gun.wheellock());
            float progress = Mth.clamp(seconds * 20 / duration, 0, 1);
            // Recruits can spend a few ticks in CARRY swapping items between gestures.
            boolean continuing = operation != FirearmLoad.Operation.STOW_RAMROD
                    && operation != FirearmLoad.Operation.TAKE_RAMROD;
            playback.holdUntil = continuing && seconds * 20 >= duration - 3 ? age + 10 : Float.NEGATIVE_INFINITY;
            clipSeconds = progress * clip.duration();
        }
        if (!loading && !action.equals("CARRY")) playback.holdUntil = Float.NEGATIVE_INFINITY;
        Map<String, Part> result = clip.sample(clipSeconds);
        if (!firstPerson && loading) {
            float planted = entity.isPassenger() ? 0 : 1 - Mth.clamp(entity.walkAnimation.speed(age - entity.tickCount) * 3, 0, 1);
            result = loadingPose(result, action, clipSeconds * 20, planted, gun.wheellock());
        }
        Map<String, Part> reference = clip.frames.get(0);
        if (handCannonShot) {
            result = anchorMainHand(result, clips.get("AIM").frames.get(0));
            if (!firstPerson) result = ignite(result, seconds, gun.profile().getPath(), false);
        }
        if (action.equals("CARRY")) result = attachHeldAccessory(result, entity.getOffhandItem());
        if (!firstPerson && action.equals("CARRY") && !entity.isPassenger()) {
            float partial = age - entity.tickCount;
            float phase = entity.walkAnimation.position(partial) * (entity.isBaby() ? 3 : 1);
            float speed = Math.min(1, entity.walkAnimation.speed(partial));
            float main = Mth.cos(phase * .6662F + (entity.getMainArm() == HumanoidArm.RIGHT ? Mth.PI : 0)) * speed;
            result = walk(result, main * .5F, -main * (entity.getOffhandItem().isEmpty() ? 1 : .5F));
        }
        if (firstPerson && action.equals("BALL")) result = alignBall(result, gun.profile().getPath());
        String view = "";
        if (firstPerson) {
            view = action.equals("AIM") || action.equals("FIRE") ? "aim"
                    : action.equals("CARRY") ? "ready" : (action.equals("WIND") || action.equals("PRIME")
                    || action.equals("PREPARE") || action.equals("SET_LOCK")) ? "wind" : "loading";
            if (view.equals("loading") && (action.equals("BALL") || action.startsWith("RAM"))) {
                reference = clips.get("POWDER").frames.get(0);
            }
            if (view.equals("wind")) {
                if (gun.wheellock()) reference = clips.get("WIND").sample(.68F);
                else {
                    view = "ignition";
                    reference = clip.sample(1F);
                }
            }
            var placed = this.firstPerson.place(gun.profile().getPath(), view, result, reference.get("weapon"));
            if (action.equals("PREPARE") && seconds > .8F) {
                var raised = this.firstPerson.place(gun.profile().getPath(), "loading", result,
                        clips.get("POWDER").frames.get(0).get("weapon"));
                placed = transition(placed, raised, ease(seconds, .8F, 1.2F), action);
            }
            if (action.equals("WIND") && seconds < .65F) {
                var rising = this.firstPerson.place(gun.profile().getPath(), "loading", result, clips.get("POWDER").frames.get(0).get("weapon"));
                placed = transition(rising, placed, ease(seconds, 0, .65F), action);
            }
            if (handCannonShot && ignitionReach(seconds) > 0) {
                var close = this.firstPerson.place(gun.profile().getPath(), "ignition", result, reference.get("weapon"));
                placed = transition(placed, close, ignitionReach(seconds), action);
                placed = ignite(placed, seconds, gun.profile().getPath(), true);
            }
            result = placed;
        } else if (FirearmClient.aiming(entity)) {
            float support = handCannonShot ? 1 - ignitionReach(seconds) : 1;
            float yaw = entity.getMainArm() == HumanoidArm.LEFT ? -aimYaw : aimYaw;
            result = aim(result, pitch, 0, yaw, support, stances.get(gun.profile().getPath()), gun.profile().getPath());
        }
        if (!firstPerson && action.equals("FIRE")) {
            float after = seconds * 20 - (handCannonShot ? FirearmActions.HAND_CANNON_SHOT_TICK : 0);
            float kick = ease(after, 0, 2) - ease(after, 2, 9);
            float settle = ease(after, 6, 10) - ease(after, 10, 16);
            if (kick > 0 || settle > 0) {
                result = shiftWeight(result, 0, new Quaternionf().rotateX((handCannonShot ? -.105F : -.08F) * kick + .019F * settle));
            }
        }
        if (!firstPerson) {
            // Holding use after the reload keeps the feet where they were.
            if (resetStep || action.equals("CARRY") && age >= playback.holdUntil && playback.currentLoading == 0)
                playback.plantedForReload = false;
            if (loading) playback.plantedForReload = true;
            if (playback.plantedForReload && !action.equals("CARRY") && entity.onGround()
                    && !entity.isPassenger() && !entity.isCrouching()) {
                float still = 1 - ease(entity.walkAnimation.speed(age - entity.tickCount), .015F, .48F);
                if (still > 0) result = reloadStance(result, still);
            }
        }
        // The wheellock fires immediately. A crossfade here would swallow the kick.
        float blendStart = action.equals("CARRY") ? Math.max(playback.changed, playback.holdUntil) : playback.changed;
        float progress = action.equals("FIRE") && gun.wheellock() ? 1 : Mth.clamp((age-blendStart)/6F,0,1);
        progress = progress*progress*(3-2*progress);
        if (!playback.previous.isEmpty() && progress < 1) {
            result = transition(playback.previous, result, progress, action);
        }
        playback.current = result;
        if (!firstPerson) {
            // AIM and FIRE share a step, even when the offhand changes.
            float stride = entity.walkAnimation.speed(age - entity.tickCount);
            boolean grounded = entity.onGround() && !entity.isPassenger() && !entity.isCrouching();
            boolean working = !playback.plantedForReload && (action.equals("AIM") || action.equals("FIRE"));
            float target = grounded && working && stride < .18F ? 1 : 0;
            playback.aimStep = resetStep || !grounded || loading ? target
                    : Mth.approach(playback.aimStep, target, dt / 7);
            float still = 1 - ease(stride, .015F, .48F);
            if (playback.aimStep > 0 && still > 0) result = aimStance(result, playback.aimStep, still);
        }
        float weight = loading ? 1 : 0;
        playback.currentLoading = playback.previous.isEmpty() ? weight : Mth.lerp(progress, playback.previousLoading, weight);
        if (firstPerson) {
            boolean support = action.equals("AIM") || action.equals("FIRE") && gun.wheellock()
                    || action.equals("SET_LOCK") || action.equals("CARRY") && playback.currentLoading > 0;
            result = this.firstPerson.hands(gun.profile().getPath(), result, action, support,
                    playback.currentLoading);
        } else if (action.equals("BALL")) result = alignBall(result, gun.profile().getPath());
        return result;
    }

    private static Map<String, Part> loadingPose(Map<String, Part> frame, String action, float tick, float planted, boolean wheellock) {
        float upright = switch (action) {
            case "PREPARE" -> ease(tick, 16, 24);
            case "POWDER", "BALL", "RAM", "RAM_STORED" -> 1;
            case "WIND" -> 1 - ease(tick, 0, 10);
            case "PRIME" -> wheellock ? 0 : 1 - ease(tick, 0, 10);
            default -> 0;
        };
        float stroke = 0;
        if (action.equals("RAM") || action.equals("RAM_STORED")) {
            float t = wheellock ? tick : tick * 139 / 150;
            stroke = ease(t, 59, 63) - ease(t, 63, 68) + ease(t, 68, 71) - ease(t, 71, 79);
        }
        Part arm = frame.get("left_arm");
        Vector3f hand = arm.rotation.transform(new Vector3f(1, -9, 0)).add(arm.position);
        float shift = (.1F * hand.x + .46F) * ease(hand.z, 3, 12);
        // Stay over the lock until the hand lets go. Straightening up between
        // the key and the flask makes the whole motion look like two bows.
        float turn = switch (action) {
            case "WIND" -> ease(tick, 3, 17);
            case "PRIME" -> wheellock ? 1 : 0;
            case "SET_LOCK" -> 1 - ease(tick, 6, 15);
            default -> 0;
        };
        float lean = switch (action) {
            case "WIND" -> ease(tick, 8, 21) - .2F * ease(tick, 31, 46);
            case "PRIME" -> wheellock ? .8F + .2F * (ease(tick, 9, 19) - ease(tick, 27, 38))
                    : ease(tick, 3, 16) - ease(tick, 26, 36);
            case "SET_LOCK" -> .8F * (1 - ease(tick, 4, 15));
            case "RAM", "RAM_STORED" -> .7F * (ease(tick, 30, 63) - ease(tick, 80, 107));
            default -> 0;
        };
        Quaternionf rotation = new Quaternionf().rotateY(.18F * turn + .24F * upright)
                .rotateX(.075F * lean + .057F * stroke).rotateZ(.055F * turn + .087F * upright);
        var pose = shiftWeight(frame, (shift - .86F * turn + .39F * upright + .35F * stroke) * planted, rotation);
        if (upright > 0) {
            // Rotate around the shoulder line. Both hands stay on the prop, even with straight arms.
            Vector3f pivot = pose.get("right_arm").position;
            Vector3f axis = new Vector3f(pose.get("left_arm").position).sub(pivot).normalize();
            Quaternionf lift = new Quaternionf().rotationAxis(-.112F * upright, axis);
            pose.replaceAll((name, part) -> switch (name) {
                case "torso", "head", "right_leg", "left_leg" -> part;
                default -> turnAround(part, pivot, lift);
            });
        }
        return pose;
    }

    private static Map<String, Part> shiftWeight(Map<String, Part> frame, float shift, Quaternionf rotation) {
        Vector3f waist = new Vector3f(0, 12, 0);
        float drop = 12 - (float)Math.sqrt(144 - shift * shift);
        Quaternionf legs = new Quaternionf().rotateZ(-(float)Math.asin(shift / 12));
        Map<String, Part> result = new HashMap<>();
        frame.forEach((name, part) -> {
            boolean leg = name.equals("right_leg") || name.equals("left_leg");
            Part moved = leg ? new Part(new Vector3f(part.position), new Quaternionf(legs).mul(part.rotation), part.scale)
                    : turnAround(part, waist, rotation);
            moved.position.add(shift, -drop, 0);
            result.put(name, moved);
        });
        return result;
    }

    private static Map<String, Part> reloadStance(Map<String, Part> frame, float weight) {
        // The torso already shifts sideways. Aim each leg at its own footprint
        // instead of adding the sway to both feet.
        var result = new HashMap<>(frame);
        result.put("right_leg", plant(frame.get("right_leg"), -3.65F, -2.85F, 0, -.18F, weight));
        result.put("left_leg", plant(frame.get("left_leg"), 3.65F, 2.85F, 0, .18F, weight));
        return result;
    }

    private static Map<String, Part> aimStance(Map<String, Part> frame, float step, float still) {
        float forward = ease(step, .12F, .92F);
        float lift = .7F * (ease(step, 0, .4F) - ease(step, .48F, 1));
        float weight = still * ease(step, 0, .25F);
        Vector3f shift = new Vector3f();
        Part rear = stepLeg(frame.get("right_leg"), -2, 0, 0, -.09F * forward);
        Part front = stepLeg(frame.get("left_leg"), 2 + 1.15F * forward, 2.8F * forward,
                lift, .06F * forward);
        shift.y = ((rear.position.y - frame.get("right_leg").position.y)
                + (front.position.y - lift - frame.get("left_leg").position.y)) * .5F;
        shift.mul(weight);
        var result = new HashMap<String, Part>();
        frame.forEach((name, part) -> result.put(name, switch (name) {
            case "right_leg" -> part.blend(rear, weight);
            case "left_leg" -> part.blend(front, weight);
            default -> new Part(new Vector3f(part.position).add(shift), part.rotation, part.scale);
        }));
        return result;
    }

    private static Part stepLeg(Part leg, float x, float z, float lift, float yaw) {
        Vector3f hip = new Vector3f(leg.position);
        hip.y = 12;
        Part stance = plant(new Part(hip, leg.rotation, leg.scale), x, z, lift, yaw, 1);
        // A tilted 4x12x4 leg touches the floor at a corner, not the centre of its sole.
        Vector3f up = new Quaternionf(stance.rotation).conjugate().transform(new Vector3f(0, 1, 0));
        stance.position.y = lift + 12 * up.y + 2 * (Math.abs(up.x) + Math.abs(up.z));
        return stance;
    }

    private static Part plant(Part leg, float x, float z, float lift, float yaw, float weight) {
        Vector3f hip = new Vector3f(leg.position);
        hip.y += lift * weight;
        Vector3f axis = new Vector3f(x, lift, z).sub(hip).normalize();
        Quaternionf planted = new Quaternionf().rotationTo(0, -1, 0, axis.x, axis.y, axis.z).rotateY(yaw);
        return new Part(hip, new Quaternionf(leg.rotation).slerp(planted, weight), leg.scale);
    }

    private static float ease(float t, float start, float end) {
        float x = Mth.clamp((t - start) / (end - start), 0F, 1F);
        return x * x * (3 - 2 * x);
    }

    static Map<String, Part> anchorMainHand(Map<String, Part> frame, Map<String, Part> aim) {
        Part restingArm = aim.get("right_arm"), restingGun = aim.get("weapon"), gun = frame.get("weapon");
        Vector3f grip = restingArm.rotation.transform(new Vector3f(-1,-9,0)).add(restingArm.position);
        Vector3f local = new Quaternionf(restingGun.rotation).conjugate()
                .transform(new Vector3f(grip).sub(restingGun.position)).div(restingGun.scale);
        Vector3f target = gun.rotation.transform(local.mul(gun.scale)).add(gun.position);
        Part arm = reach(restingArm, grip, target);
        Vector3f correction = arm.rotation.transform(new Vector3f(-1,-9,0)).add(arm.position).sub(target);
        var result = new HashMap<>(frame);
        result.put("right_arm", arm);
        // Keep the authored recoil rotation, but constrain the stock to the same
        // grip throughout the shot. The shoulder and arm length stay unchanged.
        result.put("weapon", new Part(new Vector3f(gun.position).add(correction), gun.rotation, gun.scale));
        return result;
    }

    private static float handCannonFireClipTime(float seconds) {
        float strike = FirearmActions.HAND_CANNON_IGNITION_TICK / 20F;
        // The authored clip recoils at one second. Hold its pre-shot pose while the fuse burns.
        float extra = FirearmActions.HAND_CANNON_SHOT_TICK / 20F - 1F;
        return seconds <= strike ? seconds : Math.max(strike, seconds - extra);
    }

    private static float recoilClipTime(float seconds, float shot, float authoredPeak) {
        float elapsed = seconds - shot;
        if (elapsed <= 0) return seconds;
        float peak = .05F;
        if (elapsed <= peak) return shot + elapsed / peak * authoredPeak;
        // Retiming the attack preserves the end of the authored 1.6-second recovery.
        return shot + authoredPeak + (elapsed - peak) * ((1.6F - authoredPeak) / (1.6F - peak));
    }

    private static float ignitionReach(float seconds) {
        float strike = FirearmActions.HAND_CANNON_IGNITION_TICK / 20F;
        float withdrawal = .7F;
        float weight = seconds < strike ? Mth.clamp(seconds / strike, 0, 1)
                : Mth.clamp(1 - (seconds - strike) / withdrawal, 0, 1);
        return weight * weight * (3 - 2 * weight);
    }

    private static Map<String, Part> ignite(Map<String, Part> frame, float seconds, String model, boolean firstPerson) {
        float weight = ignitionReach(seconds);
        var socket = FirearmMesh.INSTANCE.ignitionSocket(model);
        if (socket == null || weight == 0) return frame;
        Part gun = frame.get("weapon"), arm = frame.get("left_arm");
        Vector3f grip = arm.rotation.transform(new Vector3f(1,-9,0)).add(arm.position);
        Vector3f target = gun.rotation.transform(socket.mul(gun.scale)).add(gun.position);
        var result = new HashMap<>(frame);
        if (firstPerson) {
            // The camera rig rebuilds the sleeve from the palm, so keep the strike
            // lined up with the vent even while the barrel turns in the view.
            Vector3f offset = target.add(2.15F, -1.85F, -1.35F).sub(grip);
            result.put("left_arm", new Part(new Vector3f(arm.position).fma(weight, offset), arm.rotation, arm.scale));
        } else {
            target.add(gun.rotation.transform(new Vector3f(1.7F, -1.2F, .15F)));
            result.put("left_arm", reach(arm, grip, new Vector3f(grip).lerp(target, weight)));
        }
        return result;
    }

    /** Apply the same shoulder transform to the limb and everything held in that hand. */
    static Map<String, Part> walk(Map<String, Part> frame, float mainAngle, float offAngle) {
        var result = new HashMap<>(frame);
        swing(result, frame, "right_arm", mainAngle, "weapon");
        swing(result, frame, "left_arm", offAngle, "ramrod", "component", "offhand");
        return result;
    }

    private static void swing(Map<String, Part> result, Map<String, Part> frame, String armName, float angle, String... held) {
        Part arm = frame.get(armName);
        Quaternionf rotation = new Quaternionf().rotationX(angle);
        result.put(armName, new Part(arm.position, new Quaternionf(rotation).mul(arm.rotation), arm.scale));
        for (String name : held) {
            Part part = frame.get(name);
            if (part != null) result.put(name, new Part(
                    rotation.transform(new Vector3f(part.position).sub(arm.position)).add(arm.position),
                    new Quaternionf(rotation).mul(part.rotation), part.scale));
        }
    }

    static Map<String,Part> aim(Map<String,Part> frame,float pitch,float headYaw,float bodyYaw,float support,
                               FirearmAim.Stance stance, String profile) {
        float yaw = Mth.wrapDegrees(bodyYaw - headYaw);
        Part gun=frame.get("weapon"), right=frame.get("right_arm"), left=frame.get("left_arm");
        Quaternionf look=new Quaternionf().rotationYXZ(yaw*Mth.DEG_TO_RAD,pitch*Mth.DEG_TO_RAD,0);
        Vector3f leftGrip=left.rotation.transform(new Vector3f(1,-9,0)).add(left.position);
        Quaternionf orientation = new Quaternionf(look).mul(gun.rotation);
        Quaternionf mainRotation = new Quaternionf(look).mul(right.rotation);
        Quaternionf supportRotation = new Quaternionf(look).mul(left.rotation);
        Vector3f ignitionOffset=look.transform(new Vector3f(leftGrip).sub(gun.position));
        Part torso = frame.get("torso");
        Vector3f waist = torso.rotation.transform(new Vector3f(0, -12, 0)).add(torso.position);
        Vector3f forward = torso.rotation.transform(new Vector3f(0, 0, 1));
        float torsoYaw = (float)Math.atan2(forward.x,forward.z);
        float elevation = stance.elevationWeight(pitch);
        float turnYaw = Mth.lerp(elevation, stance.torsoYaw(), stance.elevated().torsoYaw());
        Vector3f shoulderOffset = new Vector3f(stance.shoulderOffset()).lerp(stance.elevated().shoulderOffset(), elevation);
        Quaternionf heading = new Quaternionf().rotationY(yaw*Mth.DEG_TO_RAD);
        Quaternionf turn = new Quaternionf(heading).rotateX(pitch*stance.elevationLean()*Mth.DEG_TO_RAD)
                .rotateY(turnYaw*Mth.DEG_TO_RAD-torsoYaw);
        right = turnAround(right, waist, turn);
        left = turnAround(left, waist, turn);
        Vector3f shoulder = heading.transform(shoulderOffset).add(right.position);
        Vector3f position = shoulder.sub(orientation.transform(new Vector3f(stance.weaponShoulder()).mul(gun.scale)));
        float depth=stance.palmDepth();
        float reach=(float)Math.sqrt(1+FirearmAim.PALM_REACH*FirearmAim.PALM_REACH+depth*depth);
        Part held = new Part(position,orientation,gun.scale);
        var mainContact=FirearmAim.contact(FirearmMesh.INSTANCE.gripRail(profile,stance.gripPart(),stance.mainGrip().x),
                held,right.position,stance.mainGrip(),reach);
        var supportContact=FirearmAim.contact(FirearmMesh.INSTANCE.gripRail(profile,stance.gripPart(),stance.supportGrip().x),
                held,left.position,stance.supportGrip(),reach);
        Map<String,Part> result=new HashMap<>(frame);
        result.put("torso", turnAround(torso, waist, turn));
        result.put("head", turnAround(frame.get("head"), waist, turn));
        for(String name:List.of("weapon","component","ramrod")) {
            Part part=frame.get(name);
            if(part!=null)result.put(name,new Part(look.transform(new Vector3f(part.position).sub(gun.position)).add(position),
                    new Quaternionf(look).mul(part.rotation),part.scale));
        }
        result.put("right_arm", new Part(right.position, FirearmAim.palm(
                new Vector3f(mainContact).sub(right.position),mainRotation,-1,depth),right.scale));
        Part supported = new Part(left.position, FirearmAim.palm(
                new Vector3f(supportContact).sub(left.position),supportRotation,1,depth),left.scale);
        if (support < 1) {
            Vector3f oldGrip=left.rotation.transform(new Vector3f(1,-9,0)).add(left.position);
            Part ignition=reach(left,oldGrip,new Vector3f(position).add(ignitionOffset));
            supported=ignition.blend(supported,support);
        }
        result.put("left_arm",supported);
        return result;
    }

    private static Part turnAround(Part part, Vector3f pivot, Quaternionf rotation) {
        return new Part(rotation.transform(new Vector3f(part.position).sub(pivot)).add(pivot),
                new Quaternionf(rotation).mul(part.rotation), part.scale);
    }

    private static Part reach(Part arm,Vector3f oldGrip,Vector3f newGrip) {
        Quaternionf delta=new Quaternionf().rotationTo(new Vector3f(oldGrip).sub(arm.position),
                new Vector3f(newGrip).sub(arm.position));
        return new Part(arm.position,delta.mul(arm.rotation),arm.scale);
    }

    static Map<String, Part> transition(Map<String, Part> from, Map<String, Part> to, float weight, String action) {
        var result = blend(from, to, weight);
        // A straight line between two world positions cuts through the hand
        // when the arm swings across the chest.
        Part main = result.get("right_arm");
        if (main != null && from.containsKey("right_arm")) {
            Part grip = relativeTo(from.get("weapon"), from.get("right_arm"))
                    .blend(relativeTo(to.get("weapon"), to.get("right_arm")), weight);
            result.put("weapon", attach(grip, main));
        }
        // A newly equipped item is already in the fist on its first frame.
        // Only clips that start with the rod stowed should follow the gun.
        if (to.containsKey("flask") && !from.containsKey("flask")) {
            Part local = relativeTo(to.get("flask"), to.get("left_arm"));
            result.put("flask", attach(local, result.get("left_arm")));
        }
        if (to.containsKey("ramrod") && !from.containsKey("ramrod")) {
            String parent = switch (action) {
                case "TAKE_RAMROD", "RAM_STORED" -> "weapon";
                default -> "left_arm";
            };
            Part local = relativeTo(to.get("ramrod"), to.get(parent));
            result.put("ramrod", attach(local, result.get(parent)));
        }
        return result;
    }

    private static Map<String, Part> blend(Map<String, Part> from, Map<String, Part> to, float weight) {
        Map<String, Part> result = new HashMap<>();
        to.forEach((name, part) -> result.put(name,from.getOrDefault(name,part).blend(part,weight)));
        // Blend accessories in hand space: world-space interpolation lets a tool leave the grip.
        for (String name : List.of("ramrod", "component", "flask")) {
            if (from.containsKey(name) && to.containsKey(name) && result.containsKey("left_arm")) {
                Part a = relativeTo(from.get(name), from.get("left_arm"));
                Part b = relativeTo(to.get(name), to.get("left_arm"));
                Part local = a.blend(b, weight);
                if (name.equals("ramrod")) {
                    // The origin is at one end. Rotate around the point inside the fist.
                    float da = gripDistance(a), db = gripDistance(b);
                    local.position.add(a.rotation.transform(new Vector3f(0,0,da * (1 - weight))))
                            .add(b.rotation.transform(new Vector3f(0,0,db * weight)))
                            .sub(local.rotation.transform(new Vector3f(0,0,Mth.lerp(weight, da, db))));
                }
                result.put(name, attach(local, result.get("left_arm")));
            }
        }
        return result;
    }

    private static float gripDistance(Part local) {
        Vector3f axis = local.rotation.transform(new Vector3f(0,0,1));
        return Mth.clamp(new Vector3f(1,-9,0).sub(local.position).dot(axis), 0, 24 * local.scale);
    }

    private static Part relativeTo(Part part, Part parent) {
        Quaternionf inverse = new Quaternionf(parent.rotation).conjugate();
        return new Part(inverse.transform(new Vector3f(part.position).sub(parent.position)),
                new Quaternionf(inverse).mul(part.rotation), part.scale);
    }

    private static Part attach(Part local, Part arm) {
        return new Part(arm.rotation.transform(new Vector3f(local.position)).add(arm.position),
                new Quaternionf(arm.rotation).mul(local.rotation), local.scale);
    }

    private static String accessoryAction(ItemStack held) {
        return held.is(SiegeworksItems.FIREARM_RAMROD.get()) ? "RAM"
                : held.getItem() instanceof RoundShotItem ? "BALL"
                : held.getItem() instanceof PowderFlaskItem ? "POWDER" : null;
    }

    private static Map<String, Part> attachHeldAccessory(Map<String, Part> frame, ItemStack held) {
        if (frame.containsKey("ramrod") || frame.containsKey("component")) return frame;
        String action = accessoryAction(held);
        if (action == null) return frame;
        String part = action.equals("RAM") ? "ramrod" : "component";
        var result = new HashMap<>(frame);
        Part arm = frame.get("left_arm");
        // Resting tools pass through the fist, perpendicular to the forearm.
        // Loading clips own their separate tool path and blend from this hand attachment.
        Part local = new Part(new Vector3f(1, -9, action.equals("RAM") ? -6 : 0), new Quaternionf(), action.equals("RAM") ? .7F : 1);
        result.put(part, attach(local, arm));
        return result;
    }

    private static Map<String, Part> alignBall(Map<String, Part> frame, String name) {
        var socket = FirearmMesh.INSTANCE.loadingSocket(name);
        Part gun = frame.get("weapon"), ball = frame.get("component");
        if (socket == null || ball == null || ball.scale <= 0) return frame;
        Vector3f muzzle = gun.rotation.transform(new Vector3f(socket.muzzle()).mul(gun.scale)).add(gun.position);
        Vector3f axis = gun.rotation.transform(new Vector3f(0,0,1));
        // The rigid Minecraft hand follows an arc. Let the ball roll to the bore axis
        // during the last short push, while the same hand continues the authored gesture.
        Vector3f position = FirearmLoadingFit.position(ball.position, muzzle, axis);
        var result = new HashMap<>(frame);
        result.put("component", new Part(position, ball.rotation, ball.scale));
        Part arm = frame.get("left_arm");
        result.put("left_arm", reach(arm, ball.position, position));
        return result;
    }

    public boolean pose(HumanoidModel<?> model, LivingEntity entity, float age, float pitch) {
        if (!holds(entity)) return false;
        var frame=sample(entity,age,false);
        if (frame.isEmpty()) return false;
        var playback = playing.get(entity);
        applyFrame(model, entity, frame, playback.currentLoading);
        playback.posedFrame = frame;
        playback.posedTick = entity.tickCount;
        return true;
    }

    /** Equipment in a Y-up armature frame, independent of vanilla player-model pivots. */
    public void renderArmatureHand(LivingEntity entity, HumanoidArm hand, PoseStack poses, MultiBufferSource buffers,
                                  int light, float partialTick, Map<String, Part> frame, Vector3f offset, ItemStack material) {
        poses.pushPose();
        poses.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180));
        if (entity.getMainArm() == HumanoidArm.LEFT) poses.scale(-1, 1, 1);
        poses.translate(entity.getMainArm() == HumanoidArm.LEFT ? offset.x : -offset.x, offset.y, -offset.z);
        renderEquipment(entity, hand, poses, buffers, light, partialTick, frame, material, true);
        poses.popPose();
    }

    private static void applyFrame(HumanoidModel<?> model, LivingEntity entity, Map<String,Part> frame, float focus) {
        boolean left=entity.getMainArm()==HumanoidArm.LEFT;
        float rightWalk = model.rightLeg.xRot, leftWalk = model.leftLeg.xRot;
        apply(model.body,frame.get("torso"),left);
        apply(left ? model.leftArm : model.rightArm,frame.get("right_arm"),left);
        apply(left ? model.rightArm : model.leftArm,frame.get("left_arm"),left);
        apply(left ? model.leftLeg : model.rightLeg,frame.get("right_leg"),left);
        apply(left ? model.rightLeg : model.leftLeg,frame.get("left_leg"),left);
        model.rightLeg.xRot += rightWalk;
        model.leftLeg.xRot += leftWalk;
        Part head = frame.get("head");
        if (focus > 0) {
            // The skin has no neck mesh to bridge a gap between the two pivots.
            head = new Part(frame.get("torso").position, head.rotation, head.scale);
            float pitch = model.head.xRot, yaw = model.head.yRot;
            apply(model.head, head, left);
            // Leave a little of the player's look direction visible.
            model.head.xRot = Mth.lerp(.85F * focus, pitch, model.head.xRot);
            model.head.yRot = Mth.lerp(.85F * focus, yaw, model.head.yRot);
            model.head.zRot *= focus;
        } else {
            model.head.setPos(left ? -head.position.x : head.position.x,24-head.position.y,-head.position.z);
        }
        model.hat.copyFrom(model.head);
    }

    private static void apply(ModelPart target, Part part, boolean left) {
        Vector3f p=new Vector3f(part.position).sub(0,24,0);
        Quaternionf q=new Quaternionf(part.rotation);
        // Study coordinates: Y up, Z forward. Vanilla model coordinates: Y down, Z back.
        q.set(q.x,-q.y,-q.z,q.w);
        if (left) q.set(q.x,-q.y,-q.z,q.w);
        Vector3f angles=modelAngles(q);
        target.setPos(left ? -p.x : p.x,-p.y,-p.z);
        target.setRotation(angles.x,angles.y,angles.z);
    }

    /** Decompose the exact Rz * Ry * Rx order used by ModelPart. */
    static Vector3f modelAngles(Quaternionf rotation) {
        var matrix = new org.joml.Matrix3f().rotation(new Quaternionf(rotation).normalize());
        float horizontal = (float)Math.hypot(matrix.m00(), matrix.m01());
        float y = (float)Math.atan2(-matrix.m02(), horizontal);
        if (horizontal < 1e-6F) {
            return new Vector3f((float)Math.atan2(-matrix.m21(), matrix.m11()), y, 0);
        }
        return new Vector3f((float)Math.atan2(matrix.m12(), matrix.m22()), y,
                (float)Math.atan2(matrix.m01(), matrix.m00()));
    }

    /** Called at the layer root, before vanilla applies the hand/item transforms. */
    public boolean renderHeld(LivingEntity entity, HumanoidArm hand, PoseStack pose, MultiBufferSource buffers, int light, float partialTick) {
        if (!holds(entity)) return false;
        // Inventory portraits and paused views can render the body at a different
        // partial tick from the client clock. Draw the prop at the wrist we just posed.
        var playback = playing.get(entity);
        float age = entity.tickCount + partialTick;
        var frame = playback != null && playback.weapon == entity.getMainHandItem().getItem()
                && playback.posedTick == entity.tickCount
                ? playback.posedFrame : sample(entity, age, false);
        if (hand != entity.getMainArm() && !entity.isUsingItem()) {
            if (!entity.getOffhandItem().is(SiegeworksItems.FIREARM_RAMROD.get())) return false;
        }
        return renderHeld(entity, hand, pose, buffers, light, partialTick, frame);
    }

    private boolean renderHeld(LivingEntity entity, HumanoidArm hand, PoseStack pose, MultiBufferSource buffers, int light, float partialTick, Map<String,Part> frame) {
        if (frame.isEmpty()) return false;
        pose.pushPose();
        pose.translate(0,1.5,0); pose.scale(1,-1,-1);
        if (entity.getMainArm()==HumanoidArm.LEFT) pose.scale(-1,1,1);
        renderEquipment(entity,hand,pose,buffers,light,partialTick,frame,playing.get(entity));
        pose.popPose(); return true;
    }

    public record Contact(Vector3f grip, Vector3f shaft, Part target, boolean component, float weight, float roll) {}

    public static Contact contact(Map<String, Part> frame, String action, boolean left) {
        Part source = frame.get(left ? "left_arm" : "right_arm");
        Vector3f grip = source.rotation.transform(new Vector3f(left ? 1 : -1, -9, 0)).add(source.position);
        Vector3f shaft=null;
        Part target = left ? frame.get("tool_grip") : null;
        float roll = 0;
        if (target != null && !frame.containsKey("ramrod")) {
            Quaternionf local = new Quaternionf(frame.get("weapon").rotation()).conjugate().mul(target.rotation());
            roll = 1.15F * (float)Math.atan2(local.y, local.w);
        }
        boolean component=left && frame.containsKey("component") && !frame.containsKey("flask");
        if(left && frame.containsKey("ramrod")) {
            Part rod=frame.get("ramrod");
            shaft=rod.rotation().transform(new Vector3f(0,0,1)).normalize();
            float distance=new Vector3f(grip).sub(rod.position()).dot(shaft);
            if (target != null) {
                // Interpolating world positions cuts across the shaft during the flip.
                float held = new Vector3f(target.position()).sub(rod.position()).dot(shaft);
                distance = Mth.lerp(target.scale(), distance, held);
            }
            var contact = new Vector3f(rod.position()).fma(Mth.clamp(distance, 0, 24 * rod.scale()), shaft);
            // Keep the approach and release instead of snapping the wrist onto a stowed prop.
            float gap = grip.distance(contact);
            float reach = switch (action) {
                case "TAKE_RAMROD", "STOW_RAMROD", "RAM_STORED" -> Mth.clamp((6 - gap) / 2, 0, 1);
                default -> Mth.clamp((7 - gap) / 3, 0, 1);
            };
            grip.lerp(contact, reach * reach * (3 - 2 * reach));
        } else if (target != null) {
            grip.lerp(target.position(), target.scale());
        } else if (left && frame.containsKey("flask")) {
            Part flask = frame.get("flask");
            // Leave the neck visible over the thumb, even on the smaller priming flask.
            var axis = flask.rotation().transform(new Vector3f(0, 1, 0));
            var contact = new Vector3f(flask.position()).add(.72F, -1.15F, -.55F)
                    .fma(-.76F * flask.scale(), axis);
            roll = -.46F * axis.x * flask.scale();
            grip.lerp(contact, Mth.clamp(flask.scale() * 2, 0, 1));
        } else if (component) {
            Part item = frame.get("component");
            grip.lerp(item.position(), Mth.clamp(item.scale() * 2, 0, 1));
        }
        Part touch = frame.get("lock_touch");
        boolean atLock = left && touch != null;
        if (atLock) {
            // Touch the lever with the corner of the hand. A centred fist hides the whole lock.
            grip.lerp(new Vector3f(touch.position()).add(1.55F, -1.1F, -.4F), touch.scale());
        }
        float tool = target != null || component || left && (action.equals("WIND") || frame.containsKey("flask"))
                ? 1 : atLock ? touch.scale() : 0;
        return new Contact(grip, shaft, target, component, tool, roll);
    }

    public Map<String, Part> reloadFrame(String model, String action, float progress) {
        var clip = models.getOrDefault(model, Map.of()).get(action);
        if (clip == null) return Map.of();
        return clip.sample(clip.duration() * progress);
    }

    private Map<String,Part> localPose(LivingEntity entity, float partialTick) {
        var stack = entity.getMainHandItem();
        var data = MinecraftVersionCompat.customData(stack);
        var clip = entity.isUsingItem() ? mechanism.get(data.getString("FirearmAction")) : null;
        if (clip != null) {
            return clip.sample((entity.level().getGameTime() - data.getLong("FirearmActionStart") + partialTick) / 20F);
        }
        var load = FirearmStack.load(stack);
        var rest = mechanism.get(switch (load.charge()) {
            case EMPTY -> "FIRE";
            case PRIMING -> "WIND";
            case PRIMED -> "PRIME";
            case READY -> "SET_LOCK";
            default -> "POWDER";
        });
        return rest == null ? Map.of() : rest.sample(rest.duration());
    }

    private void renderEquipment(LivingEntity entity, HumanoidArm hand, PoseStack pose, MultiBufferSource buffers,
                                 int light, float partialTick, Map<String,Part> frame, Playback playback) {
        renderEquipment(entity, hand, pose, buffers, light, partialTick, frame,
                playback == null ? null : playback.material, entity.isUsingItem());
    }

    private void renderEquipment(LivingEntity entity, HumanoidArm hand, PoseStack pose, MultiBufferSource buffers,
                                 int light, float partialTick, Map<String,Part> frame, ItemStack material,
                                 boolean useComponentPose) {
        FirearmItem item=(FirearmItem) entity.getMainHandItem().getItem();
        if (hand != entity.getMainArm() && FirearmClient.aiming(entity)) {
            var tag = MinecraftVersionCompat.customData(entity.getUseItem());
            if (!item.wheellock() && tag.getString("FirearmAction").equals("FIRE")) {
                float age = entity.level().getGameTime() - tag.getLong("FirearmActionStart") + partialTick;
                drawIgniter(entity, frame, pose, buffers, light, age);
            }
            return;
        }
        pose.pushPose();
        String action = MinecraftVersionCompat.customData(entity.getMainHandItem()).getString("FirearmAction");
        if (hand==entity.getMainArm()) {
            if (action.equals("PRIME") && frame.containsKey("flask")) {
                Part flask = frame.get("flask");
                if (flask.scale > .001F) {
                    pose.pushPose();
                    transform(pose, flask);
                    var space = flaskSpace(pose);
                    var cord = cords.computeIfAbsent(entity, ignored -> new FlaskCord());
                    var cap = cord.held(true, entity.tickCount + partialTick, space.basis(), space.anchor());
                    FirearmMesh.INSTANCE.render("powder_flask", pose, buffers, light, OverlayTexture.NO_OVERLAY,
                            part -> true, cap);
                    pose.popPose();
                }
            }
            if (frame.containsKey("flask") && entity.isUsingItem()
                    && (action.equals("PRIME") || action.equals("POWDER"))) {
                long start = MinecraftVersionCompat.customData(entity.getMainHandItem()).getLong("FirearmActionStart");
                FirearmEffects.powder(pose, buffers, light, frame.get("flask"), frame.get("weapon"),
                        action.equals("PRIME"), entity.level().getGameTime() - start + partialTick, item.profile().getPath());
            }
            pose.pushPose();
            transform(pose,frame.get("weapon"));
            Part rod = frame.get("ramrod");
            boolean stored = item.wheellock() && rod == null && FirearmStack.hasRod(entity.getMainHandItem());
            var parts = item.wheellock() ? localPose(entity, partialTick) : Map.<String,Part>of();
            if (frame.containsKey("key")) {
                parts = new HashMap<>(parts);
                parts.put("key", frame.get("key"));
            }
            boolean keyVisible = parts.containsKey("key");
            FirearmMesh.INSTANCE.render(item.profile().getPath(), pose, buffers, light, OverlayTexture.NO_OVERLAY,
                    name -> switch (name) {
                        case "winding_key" -> keyVisible;
                        case "ramrod_detail" -> stored;
                        default -> true;
                    }, parts);
            FirearmEffects.render(entity, item, pose, buffers, partialTick);
            pose.popPose();
            // Vanilla can skip the offhand layer entirely when the slot is empty.
            if (rod != null) {
                pose.pushPose();
                transform(pose, rod);
                FirearmMesh.INSTANCE.renderRamrod(pose, buffers, light, OverlayTexture.NO_OVERLAY);
                pose.popPose();
            }
        } else {
            if (frame.containsKey("ramrod") || action.equals("PRIME") || action.equals("PREPARE")
                    || action.equals("SET_LOCK") || action.equals("WIND")) {
                pose.popPose();
                return;
            }
            var component = frame.get("component");
            boolean usingComponent = useComponentPose && (component != null || frame.containsKey("flask"));
            ItemStack held=usingComponent && material!=null ? material : entity.getOffhandItem();
            if ((usingComponent || frame.containsKey("flask")) && held.getItem() instanceof PowderFlaskItem) {
                Part flask = frame.get("flask");
                if (flask != null && flask.scale > .001F) {
                    transform(pose, flask);
                    renderFlask(entity, held, pose, buffers, light, OverlayTexture.NO_OVERLAY, partialTick);
                }
            } else if (!held.isEmpty() && (component==null || component.scale>.0001F)) {
                if (component != null && held.getItem() instanceof RoundShotItem) {
                    renderBall(held, component, frame.get("weapon"), item, pose, buffers, light, entity);
                } else if (usingComponent) {
                    transform(pose,component); pose.scale(.5F,.5F,.5F);
                    Minecraft.getInstance().getItemRenderer().renderStatic(held,ItemDisplayContext.GROUND,light,
                            OverlayTexture.NO_OVERLAY,pose,buffers,entity.level(),entity.getId());
                } else {
                    // Match vanilla's wrist attachment and use the item's hand display,
                    // rather than shrinking a FIXED/frame model into the fist.
                    transform(pose,frame.get("left_arm"));
                    pose.scale(1,-1,-1);
                    pose.mulPose(com.mojang.math.Axis.XP.rotationDegrees(-90));
                    pose.mulPose(com.mojang.math.Axis.YP.rotationDegrees(180));
                    pose.translate(-1/16F,.125F,-.625F);
                    Minecraft.getInstance().getEntityRenderDispatcher().getItemInHandRenderer().renderItem(
                            entity, held, ItemDisplayContext.THIRD_PERSON_LEFT_HAND,true,pose,buffers,light);
                }
            }
        }
        pose.popPose();
    }

    private static void drawIgniter(LivingEntity owner, Map<String, Part> frame, PoseStack pose,
                                    MultiBufferSource buffers, int light, float age) {
        float reach = ignitionReach(age / 20F);
        if (reach <= 0 || owner.getOffhandItem().isEmpty()) return;
        var vent = FirearmMesh.INSTANCE.ignitionSocket("hand_cannon");
        if (vent == null) return;
        Part gun = frame.get("weapon"), arm = frame.get("left_arm");
        var target = gun.rotation.transform(vent.mul(gun.scale)).add(gun.position);
        var palm = arm.rotation.transform(new Vector3f(frame.containsKey("offhand") ? 0 : 1, -9, 0)).add(arm.position);
        // Keep the steel on the inner edge of the fist as it comes off the barrel.
        var delta = target.sub(palm);
        palm.fma(Math.min(.62F, 2.2F / Math.max(.01F, delta.length())), delta);
        float scale = .31F * ease(reach, 0, .35F);
        pose.pushPose();
        pose.translate(palm.x / 16, palm.y / 16, palm.z / 16);
        pose.scale(scale, scale, scale);
        Minecraft.getInstance().getItemRenderer().renderStatic(owner.getOffhandItem(), ItemDisplayContext.FIXED,
                light, OverlayTexture.NO_OVERLAY, pose, buffers, owner.level(), owner.getId());
        pose.popPose();
    }

    private void renderFlask(LivingEntity entity, ItemStack held, PoseStack pose, MultiBufferSource buffers,
                             int light, int overlay, float partialTick) {
        var tag = MinecraftVersionCompat.customData(entity.getMainHandItem());
        var parts = PowderFlaskItem.isOpen(held) ? FlaskCord.OPEN : Map.<String, Part>of();
        if (entity.isUsingItem() && "POWDER".equals(tag.getString("FirearmAction"))) {
            long start = tag.getLong("FirearmActionStart");
            var cord = cords.computeIfAbsent(entity, ignored -> new FlaskCord());
            float tick = entity.level().getGameTime() - start + partialTick;
            var space = flaskSpace(pose);
            parts = PowderFlaskItem.isOpen(held)
                    ? cord.held(true, tick, space.basis(), space.anchor())
                    : cord.sample(start, tick, space.basis(), space.anchor());
        }
        FirearmMesh.INSTANCE.render(FirearmMesh.flaskModel(held), pose, buffers, light,
                overlay, part -> true, parts);
    }

    Map<String, Part> flaskIcon(LivingEntity entity, ItemStack stack) {
        if (PowderFlaskItem.isOpen(stack)) return FlaskCord.OPEN;
        if (entity != null && entity.isUsingItem() && entity.getOffhandItem() == stack) {
            var tag = MinecraftVersionCompat.customData(entity.getMainHandItem());
            var cord = cords.get(entity);
            if (cord != null && "POWDER".equals(tag.getString("FirearmAction")))
                return cord.current(tag.getLong("FirearmActionStart"));
        }
        return Map.of();
    }

    record FlaskSpace(org.joml.Matrix3f basis, org.joml.Vector3d anchor) {}

    static FlaskSpace flaskSpace(PoseStack pose) {
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        var rotation = new Quaternionf(camera.rotation());
        //? if <1.21 {
        /*rotation.rotateY((float) Math.PI);
        *///?}
        var matrix = new org.joml.Matrix4f().rotation(rotation)
                .mul(com.mojang.blaze3d.systems.RenderSystem.getModelViewMatrix()).mul(pose.last().pose());
        var eye = camera.getPosition();
        var anchor = new org.joml.Vector3d(eye.x, eye.y, eye.z).mul(16)
                .add(matrix.transformPosition(new Vector3f(-.98f, 1.56f, 0).div(16)).mul(16));
        var basis = new org.joml.Matrix3f(matrix.normalize3x3());
        return new FlaskSpace(basis, anchor);
    }

    private static void renderBall(ItemStack held, Part ball, Part gun, FirearmItem item, PoseStack pose,
                                   MultiBufferSource buffers, int light, LivingEntity entity) {
        float diameter = (float) (10 * RoundShotSize.scale(RoundShotItem.caliber(held), 1));
        float displayDiameter = diameter * .4F;
        var socket = FirearmMesh.INSTANCE.loadingSocket(item.profile().getPath());
        if (socket != null && entity.isUsingItem()
                && MinecraftVersionCompat.customData(entity.getUseItem()).getString("FirearmAction").equals("BALL")) {
            Vector3f muzzle = gun.rotation.transform(new Vector3f(socket.muzzle()).mul(gun.scale)).add(gun.position);
            displayDiameter = FirearmLoadingFit.diameter(ball.position.distance(muzzle), displayDiameter, socket.diameter() * gun.scale);
        }
        transform(pose, new Part(ball.position, gun.rotation, ball.scale));
        float scale = displayDiameter / diameter;
        pose.scale(scale,scale,scale);
        // ItemRenderer centers its model at (8,8,8); round-shot geometry rests on Y=0.
        // NONE bypasses inventory/frame presentation transforms during physical insertion.
        pose.translate(0, .5F-diameter/32F, 0);
        Minecraft.getInstance().getItemRenderer().renderStatic(held,ItemDisplayContext.NONE,light,
                OverlayTexture.NO_OVERLAY,pose,buffers,entity.level(),entity.getId());
    }

    static void transform(PoseStack pose, Part part) {
        pose.translate(part.position.x/16,part.position.y/16,part.position.z/16);
        pose.mulPose(part.rotation);pose.scale(part.scale,part.scale,part.scale);
    }

    public boolean animatingOffhand(LivingEntity player) {
        var playback = firstPersonPlaying.get(player);
        // Vanilla keeps the last item for a few frames after the inventory swap.
        return player.isUsingItem() || player.getOffhandItem().is(SiegeworksItems.FIREARM_RAMROD.get())
                || playback != null && playback.currentLoading > 0 && Math.abs(player.tickCount - playback.lastSample) <= 1;
    }

    public boolean renderFirstPerson(net.minecraft.client.player.LocalPlayer player, PoseStack poses,
                                     MultiBufferSource buffers, int light, float partialTick) {
        if (!holds(player) || !models.containsKey(((FirearmItem)player.getMainHandItem().getItem()).profile().getPath())) return false;
        var minecraft=Minecraft.getInstance();
        if (minecraft.getCameraEntity() != player || !minecraft.options.getCameraType().isFirstPerson()) return false;
        //? if <1.21 {
        /*boolean slim=player.getModelName().equals("slim");
        var skin=player.getSkinTextureLocation();
        *///?} else {
        boolean slim=player.getSkin().model()==net.minecraft.client.resources.PlayerSkin.Model.SLIM;
        var skin=player.getSkin().texture();
        //?}
        if (wideModel==null) wideModel=new net.minecraft.client.model.PlayerModel<>(minecraft.getEntityModels().bakeLayer(net.minecraft.client.model.geom.ModelLayers.PLAYER),false);
        if (slimModel==null) slimModel=new net.minecraft.client.model.PlayerModel<>(minecraft.getEntityModels().bakeLayer(net.minecraft.client.model.geom.ModelLayers.PLAYER_SLIM),true);
        var model=slim ? slimModel : wideModel;
        var frame=sample(player,player.tickCount+partialTick,true);
        if(frame.isEmpty())return false;
        poses.pushPose();
        // View-space rig: origin at the camera, Y up, Z forward. No player height,
        // body pose or world pitch is applied to the first-person model.
        poses.scale(player.getMainArm()==HumanoidArm.LEFT ? 1 : -1,1,-1);
        var buffer=buffers.getBuffer(net.minecraft.client.renderer.RenderType.entityCutoutNoCull(skin));
        if (!player.isInvisible()) {
            boolean left=player.getMainArm()==HumanoidArm.LEFT;
            renderViewArm(left ? model.leftArm : model.rightArm,left ? model.leftSleeve : model.rightSleeve,
                    frame.get("right_arm"),poses,buffer,light,left,slim,
                    player.isModelPartShown(left ? net.minecraft.world.entity.player.PlayerModelPart.LEFT_SLEEVE : net.minecraft.world.entity.player.PlayerModelPart.RIGHT_SLEEVE));
            if (animatingOffhand(player)) renderViewArm(left ? model.rightArm : model.leftArm,left ? model.rightSleeve : model.leftSleeve,
                    frame.get("left_arm"),poses,buffer,light,!left,slim,
                    player.isModelPartShown(left ? net.minecraft.world.entity.player.PlayerModelPart.RIGHT_SLEEVE : net.minecraft.world.entity.player.PlayerModelPart.LEFT_SLEEVE));
        }
        renderEquipment(player,player.getMainArm(),poses,buffers,light,partialTick,frame,firstPersonPlaying.get(player));
        if (player.isUsingItem() || player.getOffhandItem().is(SiegeworksItems.FIREARM_RAMROD.get()))
            renderEquipment(player,player.getMainArm().getOpposite(),poses,buffers,light,partialTick,frame,firstPersonPlaying.get(player));
        poses.popPose();return true;
    }

    private static void renderViewArm(ModelPart arm, ModelPart sleeve, Part part, PoseStack pose,
                                      com.mojang.blaze3d.vertex.VertexConsumer buffer, int light,
                                      boolean leftMesh, boolean slim, boolean showSleeve) {
        pose.pushPose();
        transform(pose,part);
        pose.scale(1,-1,-1);
        // Grip coordinates use a centred fist; skin models have side-dependent pivots.
        pose.translate((leftMesh ? -1 : 1)*(slim ? .5F : 1F)/16,0,0);
        arm.setPos(0,0,0);arm.setRotation(0,0,0);
        sleeve.setPos(0,0,0);sleeve.setRotation(0,0,0);
        arm.render(pose,buffer,light,OverlayTexture.NO_OVERLAY);
        if(showSleeve)sleeve.render(pose,buffer,light,OverlayTexture.NO_OVERLAY);
        pose.popPose();
    }
}
