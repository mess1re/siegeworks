package me.mss1r.siegeworks.mixin;

import me.mss1r.siegeworks.gameplay.movement.ladder.LadderClimberSupport;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(Entity.class)
public abstract class LadderClimberMovementMixin {
    @ModifyVariable(method = "move", at = @At("HEAD"), argsOnly = true)
    private Vec3 siegeworks$constrainClimberMovement(Vec3 movement, MoverType type, Vec3 original) {
        return LadderClimberSupport.constrainMovement((Entity) (Object) this, type, movement);
    }
}
