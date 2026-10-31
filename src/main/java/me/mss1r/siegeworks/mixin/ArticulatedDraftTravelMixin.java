package me.mss1r.siegeworks.mixin;

import me.mss1r.siegeworks.gameplay.towing.*;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

@Mixin(LivingEntity.class)
public abstract class ArticulatedDraftTravelMixin {
    @ModifyArg(method = {"travel", "handleRelativeFrictionAndCalculateMovement"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;move(Lnet/minecraft/world/entity/MoverType;Lnet/minecraft/world/phys/Vec3;)V"), index = 1)
    private Vec3 siegeworks$draftAcceleration(Vec3 wanted) {
        if ((Object)this instanceof AbstractHorse horse && horse instanceof DraftTowAttachment link) {
            var cart = link.siegeworks$towedEngine();
            if (cart != null) {
                Vec3 limited = ArticulatedTowPhysics.limitAcceleration(cart, horse, wanted);
                horse.setDeltaMovement(limited);
                return limited;
            }
        }
        return wanted;
    }

    @ModifyVariable(method = "travel", at = @At("HEAD"), argsOnly = true)
    private Vec3 siegeworks$draftInput(Vec3 input) {
        if (!((Object)this instanceof AbstractHorse horse) || !(horse instanceof DraftTowAttachment link)
                || !link.siegeworks$hasTowAttachment()) return input;
        var cart = link.siegeworks$towedEngine();
        if (cart != null && horse.getFirstPassenger() instanceof Player) return input;
        if (cart != null && horse.getFirstPassenger() instanceof LivingEntity && !horse.level().isClientSide) {
            float yaw = horse.getYRot() - cart.getMovementInputSteering() * cart.getSteeringSpeedDegrees(horse);
            yaw = ArticulatedTowPhysics.clampJointYaw(cart, horse, yaw);
            horse.setYRot(yaw); horse.setYBodyRot(yaw);
            horse.setSpeed((float)cart.getVelocity(horse));
            return new Vec3(0, input.y, cart.getMovementInputForward());
        }
        horse.setDeltaMovement(0, horse.getDeltaMovement().y, 0);
        return new Vec3(0, input.y, 0);
    }
}
