package me.mss1r.siegeworks.client.entity.wagon;

import com.mojang.blaze3d.vertex.PoseStack;
import me.mss1r.siegeworks.client.entity.TowedSiegeRenderer;
import me.mss1r.siegeworks.client.harness.TowShaftRenderer;
import me.mss1r.axiomata.client.rope.RopeRenderer;
import me.mss1r.siegeworks.entity.siege.CargoWagonEntity;
import me.mss1r.siegeworks.gameplay.towing.NavalCannonRampPath;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

public final class CargoWagonRenderer extends TowedSiegeRenderer<CargoWagonEntity> {
    private static final ResourceLocation ROPE = RopeRenderer.ROPE;
    private static final Vec3 DRUM = NavalCannonRampPath.DRUM;
    private static final Vec3 GUIDE = NavalCannonRampPath.GUIDE;

    public CargoWagonRenderer(EntityRendererProvider.Context context) {
        super(context, new CargoWagonModel(), TowShaftRenderer.WAGON);
    }

    @Override
    protected void renderInModelSpace(PoseStack pose, CargoWagonEntity wagon, MultiBufferSource buffers,
                                      float partialTick, int light) {
        if (!wagon.rampsDeployed() || wagon.cargo() == null) return;
        Vec3 eye = NavalCannonRampPath.ropeEye(wagon.cargoPose(partialTick));
        if (NavalCannonRampPath.ropeUsesGuide(eye)) {
            stretch(pose, buffers, DRUM, GUIDE, light);
            stretch(pose, buffers, GUIDE, eye, light);
        } else {
            stretch(pose, buffers, DRUM, eye, light);
        }
    }

    private static void stretch(PoseStack pose, MultiBufferSource buffers, Vec3 from, Vec3 to, int light) {
        RopeRenderer.render(pose, buffers, ROPE, from, to, from.distanceTo(to), light, 0.035F);
    }
}
