package me.mss1r.siegeworks.client.entity.wagon;

import me.mss1r.siegeworks.client.entity.TowedSiegeModel;
import me.mss1r.siegeworks.entity.siege.CargoWagonEntity;
import me.mss1r.siegeworks.gameplay.towing.NavalCannonRampPath;
import me.mss1r.siegeworks.gameplay.towing.WagonLoadingGear;
import me.mss1r.siegeworks.platform.MinecraftVersionCompat;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
//? if <1.21 {
/*import software.bernie.geckolib.core.animation.AnimationState;
*///?} else {
import software.bernie.geckolib.animation.AnimationState;
//?}

public final class CargoWagonModel extends TowedSiegeModel<CargoWagonEntity> {
    private static final ResourceLocation MODEL = MinecraftVersionCompat.id("siegeworks", "geo/cargo_wagon.geo.json");
    private static final ResourceLocation TEXTURE = MinecraftVersionCompat.id("siegeworks", "textures/entity/cargo_wagon.png");
    private static final ResourceLocation ANIMATION = MinecraftVersionCompat.id("siegeworks", "animations/cargo_wagon.animation.json");

    @Override
    public ResourceLocation getModelResource(CargoWagonEntity wagon) {
        return MODEL;
    }

    @Override
    public ResourceLocation getTextureResource(CargoWagonEntity wagon) {
        return TEXTURE;
    }

    @Override
    public ResourceLocation getAnimationResource(CargoWagonEntity wagon) {
        return ANIMATION;
    }

    @Override
    public void setCustomAnimations(CargoWagonEntity wagon, long instanceId, AnimationState<CargoWagonEntity> animation) {
        super.setCustomAnimations(wagon, instanceId, animation);
        // The same two bones supply the roots of the working shafts and the timbers at rest.
        getBone("shaft_left").ifPresent(bone -> bone.setHidden(wagon.isTowed()));
        getBone("shaft_right").ifPresent(bone -> bone.setHidden(wagon.isTowed()));
        for (var wheel : CargoWagonEntity.Wheel.values()) {
            setWheelRotation(wheel.bone, wagon.renderedWheelRotation(wheel, animation.getPartialTick()));
        }
        getBone("front_steering").ifPresent(bone ->
                bone.setRotY(wagon.renderedSteering(animation.getPartialTick()) * Mth.DEG_TO_RAD));
        float gearTick = wagon.renderedLoadingGearTick(animation.getPartialTick());
        for (WagonLoadingGear.Part part : WagonLoadingGear.Part.values()) {
            getBone(part.bone()).ifPresent(bone -> {
                WagonLoadingGear.Pose pose = part.at(gearTick);
                bone.setPosX((float) pose.position().x);
                bone.setPosY((float) pose.position().y);
                bone.setPosZ((float) pose.position().z);
                bone.setRotX((float) pose.rotation().x * Mth.DEG_TO_RAD);
                bone.setRotY((float) pose.rotation().y * Mth.DEG_TO_RAD);
                bone.setRotZ((float) pose.rotation().z * Mth.DEG_TO_RAD);
            });
        }
        if (wagon.cargo() != null) {
            double cable = NavalCannonRampPath.drawnCable(wagon.cargoPose(animation.getPartialTick()));
            getBone("windlass_drum").ifPresent(bone -> bone.setRotX((float) (cable * Mth.TWO_PI)));
        }
    }
}
