package me.mss1r.siegeworks.client.entity;

import com.mojang.blaze3d.vertex.PoseStack;
import me.mss1r.axiomata.blueprint.client.renderer.ConstructionGeoRenderer;
import me.mss1r.siegeworks.entity.base.AbstractSiegeEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
//? if <1.21 {
/*import software.bernie.geckolib.core.animatable.GeoAnimatable;
*///?} else {
import software.bernie.geckolib.animatable.GeoAnimatable;
//?}
import software.bernie.geckolib.model.GeoModel;

/** Siege machines draw their unfinished builds through Axiomata's construction renderer. */
public abstract class SiegeConstructionRenderer<T extends AbstractSiegeEntity & GeoAnimatable>
        extends ConstructionGeoRenderer<T> {
    protected SiegeConstructionRenderer(EntityRendererProvider.Context context, GeoModel<T> model) {
        super(context, model);
    }

    @Override
    public void render(T entity, float yaw, float partialTick, PoseStack poses, MultiBufferSource buffers, int light) {
        // GeckoLib shares the bones. Restoring a pose after a render can flag those bones as
        // animated again, so the next gun would keep the previous gun's recoil.
        for (var bone : getGeoModel().getAnimationProcessor().getRegisteredBones()) {
            bone.resetStateChanges();
        }
        super.render(entity, yaw, partialTick, poses, buffers, light);
    }
}
