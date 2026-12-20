package me.mss1r.siegeworks.mixin;

import com.talhanation.recruits.entities.CrossBowmanEntity;
import me.mss1r.siegeworks.item.FirearmItem;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.talhanation.recruits.entities.ai.RecruitRangedCrossbowAttackGoal", remap = false)
public abstract class RecruitsCrossbowMixin {
    @Shadow @Final private CrossBowmanEntity crossBowman;

    // A point order starts the crossbow goal even when the recruit has no crossbow.
    @Inject(method = {"canUse", "canContinueToUse"}, at = @At("HEAD"), cancellable = true, remap = true)
    private void siegeworks$yieldToFirearm(CallbackInfoReturnable<Boolean> ci) {
        if (crossBowman.getMainHandItem().getItem() instanceof FirearmItem) ci.setReturnValue(false);
    }
}
