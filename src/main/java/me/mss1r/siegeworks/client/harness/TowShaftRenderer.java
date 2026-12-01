package me.mss1r.siegeworks.client.harness;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.List;
import me.mss1r.siegeworks.Siegeworks;
import me.mss1r.siegeworks.gameplay.towing.TowShafts;
import me.mss1r.siegeworks.platform.MinecraftVersionCompat;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.cache.object.GeoCube;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

public enum TowShaftRenderer {
    WAGON("tow_shaft", TowShafts.HALF_WIDTH),
    SIEGE("siege_tow_shaft", 0.75D / 16);

    private final ResourceLocation texture;
    private final ResourceLocation geometry;
    private final double halfHeight;

    TowShaftRenderer(String asset, double halfHeight) {
        this.halfHeight = halfHeight;
        texture = MinecraftVersionCompat.id(Siegeworks.MOD_ID, "textures/entity/" + asset + ".png");
        geometry = MinecraftVersionCompat.id(Siegeworks.MOD_ID, "geo/" + asset + ".geo.json");
    }

    public double halfHeight() {
        return halfHeight;
    }

    public void render(PoseStack poses, MultiBufferSource buffers, TowShafts shafts, int light) {
        var model = GeckoLibCache.getBakedModels().get(geometry);
        if (model == null) return;
        GeoCube timber = model.getBone("shaft").orElseThrow().getCubes().get(0);
        var binding = model.getBone("tip_binding").map(bone -> bone.getCubes()).orElse(List.of());
        VertexConsumer buffer = buffers.getBuffer(RenderType.entityCutout(texture));
        draw(poses, buffer, timber, binding, shafts.left(), light);
        draw(poses, buffer, timber, binding, shafts.right(), light);
    }

    private static void draw(PoseStack poses, VertexConsumer buffer, GeoCube timber, List<GeoCube> binding,
                             TowShafts.Beam beam, int light) {
        Vec3 span = beam.end().subtract(beam.start());
        float length = (float) span.length();
        if (length < 1.0E-5F) return;
        poses.pushPose();
        poses.translate(beam.start().x, beam.start().y, beam.start().z);
        poses.mulPose(Axis.YP.rotation((float) Math.atan2(span.x, span.z)));
        poses.mulPose(Axis.XP.rotation((float) -Math.atan2(span.y, span.horizontalDistance())));
        // The authored timber runs along +Y. Its end grain keeps the original UV island.
        poses.mulPose(Axis.XP.rotationDegrees(90.0F));
        float modelLength = HarnessMesh.timberLength(timber);
        HarnessMesh.draw(poses.last(), buffer, timber, length / modelLength, light);
        // The leather stays at its authored distance from the tip as the shaft changes length.
        poses.translate(0, length - modelLength, 0);
        for (GeoCube cube : binding) HarnessMesh.draw(poses.last(), buffer, cube, 1, light);
        poses.popPose();
    }
}
