package me.mss1r.siegeworks.integration.epicfight;

import me.mss1r.siegeworks.item.FirearmItem;
import me.mss1r.siegeworks.gameplay.firearm.FirearmStack;
import me.mss1r.siegeworks.gameplay.firearm.FirearmLoad;
import me.mss1r.siegeworks.platform.MinecraftVersionCompat;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import yesman.epicfight.api.animation.AnimationManager.AnimationAccessor;
import yesman.epicfight.api.animation.AnimationManager.AnimationBuilder;
import yesman.epicfight.api.animation.LivingMotion;
import yesman.epicfight.api.animation.LivingMotions;
import yesman.epicfight.api.animation.types.StaticAnimation;
import yesman.epicfight.world.capabilities.item.CapabilityItem;
import yesman.epicfight.world.capabilities.item.RangedWeaponCapability;
import yesman.epicfight.world.capabilities.item.Style;
import yesman.epicfight.world.capabilities.entitypatch.LivingEntityPatch;

public final class EpicFirearmAnimations {
    public static AnimationAccessor<? extends StaticAnimation> LIVE;
    static AnimationAccessor<StaticAnimation> ARQUEBUS_RELOAD, ARQUEBUS_ROD, HAND_CANNON_RELOAD, ARQUEBUS_SHOULDER, HAND_CANNON_SHOULDER;
    private EpicFirearmAnimations() {}

    public static void build(AnimationBuilder builder) {
        var viewmodel = builder.nextAccessor("firearm/viewmodel", EpicFirearmAnimation::viewmodel);
        LIVE = builder.nextAccessor("firearm/actions", id -> new EpicFirearmAnimation(id, viewmodel));
        HAND_CANNON_RELOAD = builder.nextAccessor("firearm/hand_cannon_reload",
                id -> new StaticAnimation(false, id, yesman.epicfight.gameasset.Armatures.BIPED));
        HAND_CANNON_SHOULDER = builder.nextAccessor("firearm/hand_cannon_shoulder",
                id -> new StaticAnimation(false, id, yesman.epicfight.gameasset.Armatures.BIPED));
        ARQUEBUS_SHOULDER = builder.nextAccessor("firearm/arquebus_shoulder",
                id -> new StaticAnimation(false, id, yesman.epicfight.gameasset.Armatures.BIPED));
        ARQUEBUS_ROD = builder.nextAccessor("firearm/arquebus_rod",
                id -> new StaticAnimation(false, id, yesman.epicfight.gameasset.Armatures.BIPED));
        ARQUEBUS_RELOAD = builder.nextAccessor("firearm/arquebus_reload",
                id -> new StaticAnimation(false, id, yesman.epicfight.gameasset.Armatures.BIPED));
    }

    public static CapabilityItem.Builder capability() {
        var builder = RangedWeaponCapability.builder().zoomInType(CapabilityItem.ZoomInType.NONE);
        builder.addAnimationsModifier(LivingMotions.CONFRONT, LIVE);
        return builder.constructor(FirearmCapability::new);
    }

    static String activeAction(LivingEntity entity) {
        var stack = entity.getMainHandItem();
        if (!(stack.getItem() instanceof FirearmItem gun)) return "";
        String action = MinecraftVersionCompat.customData(stack).getString("FirearmAction");
        // EF cancels local item use when the offhand changes. The server's loading
        // action remains active through that change and is cleared on cancellation.
        if (actionMotion(action) == LivingMotions.RELOAD) return action;
        if (entity.isUsingItem() && !action.isEmpty()) {
            return entity.getUsedItemHand() == InteractionHand.MAIN_HAND && actionMotion(action) == LivingMotions.AIM
                    ? action : "";
        }
        return FirearmStack.load(stack).accepts(FirearmLoad.Operation.FIRE, gun.wheellock()) ? "GUARD" : "";
    }

    static LivingMotion actionMotion(String action) {
        return switch (action) {
            case "GUARD" -> LivingMotions.CONFRONT;
            case "AIM", "FIRE" -> LivingMotions.AIM;
            case "POWDER", "BALL", "RAM", "STOW_RAMROD", "TAKE_RAMROD", "RAM_STORED", "PREPARE", "WIND", "PRIME", "SET_LOCK" -> LivingMotions.RELOAD;
            default -> null;
        };
    }

    private static final class FirearmCapability extends RangedWeaponCapability {
        FirearmCapability(CapabilityItem.Builder builder) {
            super((RangedWeaponCapability.Builder) builder);
        }

        @Override public Style getStyle(LivingEntityPatch<?> patch) {
            // Firearms need the offhand for the loading and ignition items.
            return CapabilityItem.Styles.ONE_HAND;
        }

        @Override public LivingMotion getLivingMotion(LivingEntityPatch<?> patch, InteractionHand hand) {
            if (hand != InteractionHand.MAIN_HAND) return null;
            var entity = patch.getOriginal();
            // Switching layers here would blend through EF's default tool rotation.
            if (!patch.isFirstPerson() && entity.isUsingItem() && entity.getUsedItemHand() == InteractionHand.OFF_HAND)
                return null;
            return LivingMotions.CONFRONT;
        }
    }
}
