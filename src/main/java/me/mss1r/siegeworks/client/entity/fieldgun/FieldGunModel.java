package me.mss1r.siegeworks.client.entity.fieldgun;

import me.mss1r.siegeworks.Siegeworks;
import me.mss1r.siegeworks.client.entity.TowedSiegeModel;
import me.mss1r.siegeworks.entity.siege.AbstractFieldGunEntity;
import me.mss1r.siegeworks.entity.siege.NavalCannonElevation;
import me.mss1r.siegeworks.entity.siege.NavalCannonEntity;
import me.mss1r.siegeworks.entity.siege.CargoWagonEntity;
import me.mss1r.siegeworks.gameplay.towing.NavalCannonRampPath;
import me.mss1r.siegeworks.platform.MinecraftVersionCompat;
import net.minecraft.resources.ResourceLocation;
//? if <1.21 {
/*import software.bernie.geckolib.core.animation.AnimationState;
*///?} else {
import software.bernie.geckolib.animation.AnimationState;
//?}

public final class FieldGunModel<T extends AbstractFieldGunEntity> extends TowedSiegeModel<T> {
    private final ResourceLocation modelResource;
    private final String assetName;
    private final ResourceLocation animationResource;

    public FieldGunModel(String assetName) {
        this.modelResource = MinecraftVersionCompat.id(Siegeworks.MOD_ID, "geo/" + assetName + ".geo.json");
        this.assetName = assetName;
        this.animationResource = MinecraftVersionCompat.id(Siegeworks.MOD_ID, "animations/" + assetName + ".animation.json");
    }

    @Override
    public ResourceLocation getModelResource(T animatable) {
        return modelResource;
    }

    @Override
    public ResourceLocation getTextureResource(T animatable) {
        return MinecraftVersionCompat.id(Siegeworks.MOD_ID,
                "textures/entity/" + assetName
                        + (animatable instanceof NavalCannonEntity ? "" : animatable.finishTextureSuffix()) + ".png");
    }

    @Override
    public ResourceLocation getAnimationResource(T animatable) {
        return animationResource;
    }

    @Override
    public void setCustomAnimations(T animatable, long instanceId, AnimationState<T> animationState) {
        super.setCustomAnimations(animatable, instanceId, animationState);
        animatable.updateRenderedAim(animationState.getPartialTick());

        if (animatable instanceof NavalCannonEntity gun) {
            float elevation = animatable.getRenderedModelPitch();
            getBone("naval_cannon").ifPresent(bone ->
                    bone.setRotX((float) Math.toRadians(gun.renderedCargoPitch(animationState.getPartialTick()))));
            getBone("barrel_aim").ifPresent(bone -> bone.setRotX((float) Math.toRadians(elevation)));
            getBone("elevation_slide").ifPresent(bone -> bone.setPosZ(NavalCannonElevation.slideOffset(elevation)));
            float frontOffset;
            float rearOffset;
            if (gun.getVehicle() instanceof CargoWagonEntity wagon) {
                var pose = wagon.cargoPose(animationState.getPartialTick());
                frontOffset = NavalCannonRampPath.wheelRotation(pose, 3.5D);
                rearOffset = NavalCannonRampPath.wheelRotation(pose, 3.3D);
            } else {
                // Sample the carriage once so wheel roll follows its actual animation and blend.
                float travel = getBone("recoil").map(bone -> bone.getPosZ()).orElse(0.0F);
                frontOffset = (float) Math.toDegrees(travel / 3.5D);
                rearOffset = (float) Math.toDegrees(travel / 3.3D);
            }
            setWheelRotation("wheel_front_left", gun.getLeftWheelRotation() + frontOffset);
            setWheelRotation("wheel_front_right", gun.getRightWheelRotation() + frontOffset);
            setWheelRotation("wheel_rear_left", gun.getLeftWheelRotation() + rearOffset);
            setWheelRotation("wheel_rear_right", gun.getRightWheelRotation() + rearOffset);
            return;
        }

        getBone("base").ifPresent(bone ->
                bone.setRotX((float) Math.toRadians(animatable.getRenderedTowBasePitch())));
        getBone("cannon_aim").ifPresent(bone ->
                bone.setRotX((float) Math.toRadians(animatable.getRenderedModelPitch())));
    }
}
