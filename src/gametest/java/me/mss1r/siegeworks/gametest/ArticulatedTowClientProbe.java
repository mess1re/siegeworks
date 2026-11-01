package me.mss1r.siegeworks.gametest;

import com.mojang.logging.LogUtils;
import me.mss1r.siegeworks.entity.base.AbstractSiegeEntity;
import me.mss1r.siegeworks.gameplay.towing.*;
import me.mss1r.siegeworks.registry.SiegeworksEntities;
import net.minecraft.client.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.animal.horse.Horse;
import net.minecraft.world.item.*;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.*;

/** Connected vanilla horse control and independently predicted cart, not a scripted cart transform. */
public final class ArticulatedTowClientProbe {
    private static volatile int engineId = -1;
    private static boolean started, switching = true;
    private static int index, age, failures, moving, frozenInterpolationTicks;
    private static int diagnosticTicks;
    private static Vec3 previousHorsePosition, previousHorseVelocity;
    private static double maximumAcceleration;
    private static double maximumAngle, maximumBodyAngle, maximumHitchError, distance, previousZ;
    private static final StringBuilder FRAMES = new StringBuilder("index,age,partial,horseX,horseY,horseZ,cartX,cartY,cartZ,horseYaw,cartYaw,cameraX,cameraY,cameraZ\n");

    public static void tick() {
        var mc = Minecraft.getInstance();
        if (mc.screen instanceof net.minecraft.client.gui.screens.PauseScreen) mc.setScreen(null);
        if (mc.player != null && mc.level != null && ++diagnosticTicks % 100 == 0) {
            var entity = mc.level.getEntity(engineId);
            LogUtils.getLogger().info("ARTICULATED_PROGRESS age={} index={} screen={} engine={} mount={}", age, index,
                    mc.screen == null ? "none" : mc.screen.getClass().getSimpleName(), entity,
                    entity instanceof AbstractSiegeEntity siege ? siege.getTowingMount() : null);
            if (diagnosticTicks >= 1800) throw new IllegalStateException("Articulated scene did not complete");
        }
        if (mc.player == null || mc.level == null || mc.screen != null || mc.getSingleplayerServer() == null) return;
        if (!started) { started = true; mc.options.pauseOnLostFocus = false; prepare(); }
        if (!(mc.level.getEntity(engineId) instanceof AbstractSiegeEntity cart)
                || !(cart.getTowingMount() instanceof Horse horse)) return;
        if (switching) {
            switching = false; age = failures = moving = frozenInterpolationTicks = 0;
            maximumAngle = maximumBodyAngle = maximumHitchError = distance = maximumAcceleration = 0;
            previousHorsePosition = previousHorseVelocity = null; previousZ = cart.getZ();
            if (index < 2 && !HarnessPlacementClientProbe.verify(cart)) failures++;
        }
        age++;
        if (age == 15) mc.getSingleplayerServer().execute(() -> {
            var engine = (AbstractSiegeEntity)mc.getSingleplayerServer().overworld().getEntity(engineId);
            mc.getSingleplayerServer().getPlayerList().getPlayers().get(0).startRiding(engine.getTowingMount(), true);
        });
        mc.options.keyUp.setDown(age >= 30 && age < 110 || age >= 210 && age < 260);
        mc.options.keyLeft.setDown(age >= 225 && age < 235);
        mc.options.keyRight.setDown(age >= 240 && age < 250);
        mc.options.keyDown.setDown(age >= 140 && age < 180);
        float yaw = age < 55 ? 0 : Math.min(55, (age-55)*1.5F);
        if (age >= 210) yaw = cart.getYRot() + (age / 10 % 2 == 0 ? 80 : -80);
        if (age >= 110 && age < 140) yaw = cart.getYRot() + (age < 125 ? 179 : 181);
        mc.player.setYRot(yaw); mc.player.yRotO = yaw;
        boolean capture = age >= 99 && age <= 101 || age >= 124 && age <= 126;
        float pitch = capture ? -65 : 20;
        mc.player.setXRot(pitch); mc.player.xRotO = pitch;
        mc.options.setCameraType(capture ? CameraType.THIRD_PERSON_FRONT : CameraType.THIRD_PERSON_BACK);
        if (age > 35 && age < 260) {
            double angle = Math.abs(net.minecraft.util.Mth.wrapDegrees(horse.getYRot() - cart.getYRot()));
            maximumAngle = Math.max(maximumAngle, angle);
            maximumBodyAngle = Math.max(maximumBodyAngle,
                    Math.abs(net.minecraft.util.Mth.wrapDegrees(horse.yBodyRot - cart.yBodyRot)));
            double hitch = horse.position().distanceTo(ArticulatedTowPhysics.shaftHingeWorld(cart));
            maximumHitchError = Math.max(maximumHitchError, Math.abs(hitch-ArticulatedTowPhysics.drawbarLength(cart)));
            if (horse.isPassenger() || SiegeTowingController.engineFor(horse) != cart) failures++;
            double step = Math.abs(cart.getZ()-previousZ);
            if (step > .02 && cart.position().subtract(new Vec3(cart.xOld, cart.yOld, cart.zOld)).horizontalDistance() < .001) frozenInterpolationTicks++;
            distance += step;
            if (step > .001) moving++;
        }
        if (previousHorsePosition != null) {
            Vec3 velocity = horse.position().subtract(previousHorsePosition).multiply(1, 0, 1);
            if (age >= 215 && age < 258 && previousHorseVelocity != null)
                maximumAcceleration = Math.max(maximumAcceleration, velocity.subtract(previousHorseVelocity).length());
            previousHorseVelocity = velocity;
        }
        previousHorsePosition = horse.position();
        previousZ = cart.getZ();
        if (age == 100 || age == 125) net.minecraft.client.Screenshot.grab(mc.gameDirectory,
                "articulated-" + index + "-" + age + ".png", mc.getMainRenderTarget(), m -> {});
        if (age != 280) return;
        mc.options.keyUp.setDown(false); mc.options.keyDown.setDown(false);
        mc.options.keyLeft.setDown(false); mc.options.keyRight.setDown(false);
        if (maximumAngle < 3 || maximumAngle > cart.towingController().maximumJointAngle(horse) + .6
                || maximumBodyAngle > cart.towingController().maximumJointAngle(horse) + .6
                || maximumHitchError > .03 || moving < 40 || distance < 1 || frozenInterpolationTicks > 0
                || maximumAcceleration > Math.max(cart.getDriveAcceleration(horse), cart.getDriveDeceleration(horse)) + .001) failures++;
        LogUtils.getLogger().info("ARTICULATED_CLIENT {} type={} failures={} angle={} bodyAngle={} hitchError={} moving={} distance={} acceleration={} frozenInterpolation={} horseFirst={}",
                failures == 0 ? "PASS" : "FAIL", index % 2 == 0 ? "onager" : "culverin", failures,
                maximumAngle, maximumBodyAngle, maximumHitchError, moving, distance, maximumAcceleration, frozenInterpolationTicks, index >= 2);
        if (++index == 4) {
            try { java.nio.file.Files.writeString(mc.gameDirectory.toPath().resolve("articulated-frames.csv"), FRAMES); }
            catch (java.io.IOException e) { throw new IllegalStateException(e); }
            mc.stop(); return;
        }
        prepare();
    }

    public static void frame() {
        var mc = Minecraft.getInstance();
        if (switching || mc.level == null || !(mc.level.getEntity(engineId) instanceof AbstractSiegeEntity cart)
                || !(cart.getTowingMount() instanceof Horse horse)) return;
        //? if forge {
        /*float partial = mc.getFrameTime();
        *///?} else {
        float partial = mc.getTimer().getGameTimeDeltaPartialTick(false);
        //?}
        Vec3 h = renderedPosition(horse, partial), c = renderedPosition(cart, partial);
        FRAMES.append(index).append(',').append(age).append(',').append(partial)
                .append(',').append(h.x).append(',').append(h.y).append(',').append(h.z)
                .append(',').append(c.x).append(',').append(c.y).append(',').append(c.z)
                .append(',').append(net.minecraft.util.Mth.rotLerp(partial, horse.yBodyRotO, horse.yBodyRot))
                .append(',').append(net.minecraft.util.Mth.rotLerp(partial, cart.yBodyRotO, cart.yBodyRot))
                .append(',').append(mc.gameRenderer.getMainCamera().getPosition().x)
                .append(',').append(mc.gameRenderer.getMainCamera().getPosition().y)
                .append(',').append(mc.gameRenderer.getMainCamera().getPosition().z).append('\n');
    }
    private static Vec3 renderedPosition(Entity entity, float partial) {
        return new Vec3(net.minecraft.util.Mth.lerp(partial, entity.xOld, entity.getX()),
                net.minecraft.util.Mth.lerp(partial, entity.yOld, entity.getY()),
                net.minecraft.util.Mth.lerp(partial, entity.zOld, entity.getZ()));
    }
    private static void prepare() {
        var mc = Minecraft.getInstance(); switching = true; engineId = -1;
        mc.getSingleplayerServer().execute(() -> {
            var level = mc.getSingleplayerServer().overworld();
            var player = mc.getSingleplayerServer().getPlayerList().getPlayers().get(0);
            player.stopRiding();
            level.getEntities((Entity)null, new AABB(-50,90,-50,50,135,50), e -> e != player).forEach(Entity::discard);
            for (var pos : BlockPos.betweenClosed(new BlockPos(-45,99,-45), new BlockPos(45,125,45))) {
                if (pos.getY()==99) level.setBlockAndUpdate(pos, Blocks.CALCITE.defaultBlockState());
                else if (!level.getBlockState(pos).isAir()) level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            }
            player.setGameMode(GameType.CREATIVE); player.teleportTo(7,100,0);
            var horse = index >= 2 ? EntityType.HORSE.create(level) : null;
            var cart = index % 2 == 0 ? SiegeworksEntities.ONAGER_ENTITY.get().create(level)
                    : SiegeworksEntities.CULVERIN_ENTITY.get().create(level);
            cart.setPos(.5,100,.5); cart.applyYaw(0);
            if (horse == null) horse = EntityType.HORSE.create(level);
            horse.setTamed(true);
            //? if forge {
            /*horse.equipSaddle(net.minecraft.sounds.SoundSource.NEUTRAL);
            *///?} else {
            horse.equipSaddle(new ItemStack(Items.SADDLE), null);
            //?}
            horse.setPos(.5,100,7);
            if (index >= 2) { level.addFreshEntity(horse); level.addFreshEntity(cart); }
            else { level.addFreshEntity(cart); level.addFreshEntity(horse); }
            if (!cart.towingController().attachMount(horse)) throw new IllegalStateException("Could not hitch the test horse");
            engineId = cart.getId();
        });
    }
}
