package me.mss1r.siegeworks.mixin;

import me.mss1r.siegeworks.gameplay.towing.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
public abstract class ArticulatedTowCollisionMixin {
    @Inject(method = "remove", at = @At("HEAD"))
    private void siegeworks$releaseRemovedAnimal(Entity.RemovalReason reason, CallbackInfo ci) {
        if ((Object)this instanceof AbstractHorse horse && !horse.level().isClientSide
                && (reason.shouldDestroy() || reason == Entity.RemovalReason.CHANGED_DIMENSION)
                && horse instanceof DraftTowAttachment link) {
            var cart = link.siegeworks$towedEngine();
            if (cart != null) cart.towingController().detachMount();
        }
    }
    @Inject(method = "isPassengerOfSameVehicle", at = @At("HEAD"), cancellable = true)
    private void siegeworks$jointAssembly(Entity other, CallbackInfoReturnable<Boolean> cir) {
        Entity selfRoot = ((Entity)(Object)this).getRootVehicle();
        Entity otherRoot = other.getRootVehicle();
        if (selfRoot instanceof AbstractHorse horse && horse instanceof DraftTowAttachment link
                && link.siegeworks$towedEngine() == otherRoot
                || otherRoot instanceof AbstractHorse horse2 && horse2 instanceof DraftTowAttachment link2
                && link2.siegeworks$towedEngine() == selfRoot) cir.setReturnValue(true);
    }
    @Inject(method = "collide", at = @At("RETURN"), cancellable = true)
    private void siegeworks$cartClearance(Vec3 wanted, CallbackInfoReturnable<Vec3> cir) {
        if ((Object)this instanceof AbstractHorse horse && horse instanceof DraftTowAttachment link) {
            var siege = link.siegeworks$towedEngine();
            if (siege != null) cir.setReturnValue(ArticulatedTowPhysics.constrain(siege, horse, cir.getReturnValue()));
        }
    }
}
