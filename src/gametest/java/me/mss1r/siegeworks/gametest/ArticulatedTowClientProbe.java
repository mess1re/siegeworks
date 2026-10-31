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
    private static int index, age, failures, moving;
    private static double maximumAngle, maximumBodyAngle, maximumHitchError, distance, previousZ;

    public static void tick() {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.screen != null || mc.getSingleplayerServer() == null) return;
        if (!started) { started = true; mc.options.pauseOnLostFocus = false; prepare(); }
        if (!(mc.level.getEntity(engineId) instanceof AbstractSiegeEntity cart)
                || !(cart.getTowingMount() instanceof Horse horse)) return;
        if (switching) {
            switching = false; age = failures = moving = 0;
            maximumAngle = maximumBodyAngle = maximumHitchError = distance = 0; previousZ = cart.getZ();
        }
        age++;
        if (age == 15) mc.getSingleplayerServer().execute(() -> {
            var engine = (AbstractSiegeEntity)mc.getSingleplayerServer().overworld().getEntity(engineId);
            mc.getSingleplayerServer().getPlayerList().getPlayers().get(0).startRiding(engine.getTowingMount(), true);
        });
        mc.options.keyUp.setDown(age >= 30 && age < 110);
        mc.options.keyDown.setDown(age >= 140 && age < 180);
        float yaw = age < 55 ? 0 : Math.min(55, (age-55)*1.5F);
        if (age >= 110 && age < 140) yaw = cart.getYRot() + (age < 125 ? 179 : 181);
        mc.player.setYRot(yaw); mc.player.yRotO = yaw;
        boolean capture = age >= 99 && age <= 101 || age >= 124 && age <= 126;
        float pitch = capture ? -65 : 20;
        mc.player.setXRot(pitch); mc.player.xRotO = pitch;
        mc.options.setCameraType(capture ? CameraType.THIRD_PERSON_FRONT : CameraType.THIRD_PERSON_BACK);
        if (age > 35 && age < 180) {
            double angle = Math.abs(net.minecraft.util.Mth.wrapDegrees(horse.getYRot() - cart.getYRot()));
            maximumAngle = Math.max(maximumAngle, angle);
            maximumBodyAngle = Math.max(maximumBodyAngle,
                    Math.abs(net.minecraft.util.Mth.wrapDegrees(horse.yBodyRot - cart.yBodyRot)));
            double hitch = horse.position().subtract(cart.position().add(cart.towPivotWorldOffset())).horizontalDistance();
            maximumHitchError = Math.max(maximumHitchError, Math.abs(hitch-ArticulatedTowPhysics.drawbarLength(cart)));
            if (horse.isPassenger() || SiegeTowingController.engineFor(horse) != cart) failures++;
            double step = Math.abs(cart.getZ()-previousZ);
            distance += step;
            if (step > .001) moving++;
        }
        previousZ = cart.getZ();
        if (age == 100 || age == 125) net.minecraft.client.Screenshot.grab(mc.gameDirectory,
                "articulated-" + index + "-" + age + ".png", mc.getMainRenderTarget(), m -> {});
        if (age != 200) return;
        mc.options.keyUp.setDown(false); mc.options.keyDown.setDown(false);
        if (maximumAngle < 3 || maximumAngle > ArticulatedTowPhysics.MAX_JOINT_ANGLE + .2
                || maximumBodyAngle > ArticulatedTowPhysics.MAX_JOINT_ANGLE + .2
                || maximumHitchError > .03 || moving < 40 || distance < 1) failures++;
        LogUtils.getLogger().info("ARTICULATED_CLIENT {} type={} failures={} angle={} bodyAngle={} hitchError={} moving={} distance={}",
                failures == 0 ? "PASS" : "FAIL", index == 0 ? "onager" : "culverin", failures,
                maximumAngle, maximumBodyAngle, maximumHitchError, moving, distance);
        if (++index == 2) { mc.stop(); return; }
        prepare();
    }
    private static void prepare() {
        var mc = Minecraft.getInstance(); switching = true;
        mc.getSingleplayerServer().execute(() -> {
            var level = mc.getSingleplayerServer().overworld();
            var player = mc.getSingleplayerServer().getPlayerList().getPlayers().get(0);
            player.stopRiding();
            level.getEntities((Entity)null, new AABB(-50,90,-50,50,135,50), e -> e != player).forEach(Entity::discard);
            for (var pos : BlockPos.betweenClosed(new BlockPos(-30,99,-30), new BlockPos(30,125,30))) {
                if (pos.getY()==99) level.setBlockAndUpdate(pos, Blocks.CALCITE.defaultBlockState());
                else if (!level.getBlockState(pos).isAir()) level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            }
            player.setGameMode(GameType.CREATIVE); player.teleportTo(7,100,0);
            var cart = index == 0 ? SiegeworksEntities.ONAGER_ENTITY.get().create(level)
                    : SiegeworksEntities.CULVERIN_ENTITY.get().create(level);
            cart.setPos(.5,100,.5); cart.applyYaw(0); level.addFreshEntity(cart);
            var horse = EntityType.HORSE.create(level);
            horse.setTamed(true);
            //? if forge {
            /*horse.equipSaddle(net.minecraft.sounds.SoundSource.NEUTRAL);
            *///?} else {
            horse.equipSaddle(new ItemStack(Items.SADDLE), null);
            //?}
            horse.setPos(.5,100,7); level.addFreshEntity(horse);
            if (!cart.towingController().attachMount(horse)) throw new IllegalStateException("Could not hitch the test horse");
            engineId = cart.getId();
        });
    }
}
