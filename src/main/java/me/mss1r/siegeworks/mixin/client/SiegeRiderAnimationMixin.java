package me.mss1r.siegeworks.mixin.client;

import me.mss1r.siegeworks.entity.base.AbstractSiegeEntity;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(LivingEntityRenderer.class)
public abstract class SiegeRiderAnimationMixin {
    // Match NeoForge's sitting check for pose, body yaw and walking animation on Fabric.
    @Redirect(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/LivingEntity;isPassenger()Z"))
    private boolean siegeworks$usesRidingAnimation(LivingEntity entity) {
        if (entity.getVehicle() instanceof AbstractSiegeEntity siege) {
            return siege.shouldRiderSit() && !(entity instanceof AbstractHorse && siege.isTowed());
        }
        return entity.isPassenger();
    }
}
