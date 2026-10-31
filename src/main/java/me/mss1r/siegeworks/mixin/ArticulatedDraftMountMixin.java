package me.mss1r.siegeworks.mixin;

import java.util.UUID;
import me.mss1r.siegeworks.entity.base.AbstractSiegeEntity;
import me.mss1r.siegeworks.gameplay.towing.DraftTowAttachment;
import me.mss1r.siegeworks.gameplay.towing.ArticulatedTowPhysics;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.animal.horse.AbstractHorse;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec2;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;

@Mixin(AbstractHorse.class)
public abstract class ArticulatedDraftMountMixin implements DraftTowAttachment {
    @Unique private static final EntityDataAccessor<Integer> siegeworks$CART =
            SynchedEntityData.defineId(AbstractHorse.class, EntityDataSerializers.INT);
    @Unique private UUID siegeworks$cartUuid;
    @Unique private AbstractSiegeEntity siegeworks$cart;
    @Unique private BlockPos siegeworks$cartPosition;
    @Unique private int siegeworks$missingTicks;

    @Inject(method = "defineSynchedData", at = @At("TAIL"))
    //? if forge {
    /*private void siegeworks$defineCart(CallbackInfo ci) {
        ((AbstractHorse)(Object)this).getEntityData().define(siegeworks$CART, -1);
    *///?} else {
    private void siegeworks$defineCart(SynchedEntityData.Builder builder, CallbackInfo ci) {
        builder.define(siegeworks$CART, -1);
        //?}
    }

    @Override public boolean siegeworks$hasTowAttachment() {
        return ((AbstractHorse)(Object)this).getEntityData().get(siegeworks$CART) != -1;
    }
    @Override public AbstractSiegeEntity siegeworks$towedEngine() {
        AbstractHorse horse = (AbstractHorse)(Object)this;
        if (siegeworks$cart != null && siegeworks$cart.isAlive() && siegeworks$cart.level() == horse.level()
                && siegeworks$cart.getId() == horse.getEntityData().get(siegeworks$CART)
                && horse.getUUID().equals(siegeworks$cart.articulatedMountUuid())) return siegeworks$cart;
        siegeworks$cart = null;
        var entity = horse.level().getEntity(horse.getEntityData().get(siegeworks$CART));
        if (entity == null && horse.level() instanceof ServerLevel level && siegeworks$cartUuid != null)
            entity = level.getEntity(siegeworks$cartUuid);
        if (entity instanceof AbstractSiegeEntity siege) {
            if (horse.getUUID().equals(siege.articulatedMountUuid())) {
                siegeworks$cart = siege;
                return siege;
            }
            if (!horse.level().isClientSide) siegeworks$setTowAttachment(null);
        }
        return null;
    }
    @Override public void siegeworks$setTowAttachment(AbstractSiegeEntity siege) {
        var horse = (AbstractHorse)(Object)this;
        siegeworks$cart = siege;
        siegeworks$cartUuid = siege == null ? null : siege.getUUID();
        siegeworks$cartPosition = siege == null ? null : siege.blockPosition();
        horse.getEntityData().set(siegeworks$CART, siege == null ? -1 : siege.getId());
        siegeworks$missingTicks = 0;
    }
    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void siegeworks$saveCart(CompoundTag tag, CallbackInfo ci) {
        if (siegeworks$cartUuid != null) {
            tag.putUUID("SiegeTow", siegeworks$cartUuid);
            if (siegeworks$cartPosition != null) tag.putLong("SiegeTowPosition", siegeworks$cartPosition.asLong());
        }
    }
    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void siegeworks$loadCart(CompoundTag tag, CallbackInfo ci) {
        siegeworks$cart = null;
        siegeworks$cartUuid = tag.hasUUID("SiegeTow") ? tag.getUUID("SiegeTow") : null;
        siegeworks$cartPosition = tag.contains("SiegeTowPosition") ? BlockPos.of(tag.getLong("SiegeTowPosition")) : null;
        ((AbstractHorse)(Object)this).getEntityData().set(siegeworks$CART, siegeworks$cartUuid == null ? -1 : -2);
    }
    @Inject(method = "getRiddenSpeed", at = @At("RETURN"), cancellable = true)
    private void siegeworks$draftSpeed(Player player, CallbackInfoReturnable<Float> cir) {
        var siege = siegeworks$towedEngine();
        if (siege != null) cir.setReturnValue(Math.min(cir.getReturnValue(), (float)siege.getVelocity((AbstractHorse)(Object)this)));
        else if (siegeworks$hasTowAttachment()) cir.setReturnValue(0F);
    }
    @Inject(method = "getRiddenRotation", at = @At("RETURN"), cancellable = true)
    private void siegeworks$jointAngle(LivingEntity rider, CallbackInfoReturnable<Vec2> cir) {
        var siege = siegeworks$towedEngine();
        if (siege == null) return;
        var rotation = cir.getReturnValue();
        float yaw = ArticulatedTowPhysics.steer(siege, (AbstractHorse)(Object)this, rotation.y);
        cir.setReturnValue(new Vec2(rotation.x, yaw));
    }
    @Inject(method = "tick", at = @At("HEAD"))
    private void siegeworks$beginTowMotion(CallbackInfo ci) {
        var siege = siegeworks$towedEngine();
        if (siege != null) siege.towingController().beginHorseTick((AbstractHorse)(Object)this);
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void siegeworks$finishTow(CallbackInfo ci) {
        var horse = (AbstractHorse)(Object)this;
        var siege = siegeworks$towedEngine();
        if (siege != null) {
            if (!(horse.getControllingPassenger() instanceof Player)) {
                horse.setYRot(ArticulatedTowPhysics.clampJointYaw(siege, horse, horse.getYRot()));
                horse.setYBodyRot(ArticulatedTowPhysics.clampJointYaw(siege, horse, horse.yBodyRot));
            }
            siegeworks$missingTicks = 0;
            siegeworks$cartPosition = siege.blockPosition();
            if (!horse.level().isClientSide || horse.isControlledByLocalInstance())
                ArticulatedTowPhysics.follow(siege, horse);
        } else if (!horse.level().isClientSide && siegeworks$hasTowAttachment() && ++siegeworks$missingTicks > 100
                && siegeworks$cartPosition != null && horse.level().hasChunkAt(siegeworks$cartPosition)) {
            siegeworks$setTowAttachment(null);
        }
    }
}
