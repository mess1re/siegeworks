package me.mss1r.siegeworks.client.harness;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import java.util.EnumMap;
import me.mss1r.siegeworks.Siegeworks;
import me.mss1r.siegeworks.gameplay.towing.DraftHarness;
import me.mss1r.siegeworks.platform.MinecraftVersionCompat;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import software.bernie.geckolib.cache.GeckoLibCache;
import software.bernie.geckolib.cache.object.GeoBone;
//? if <1.21 {
/*import static software.bernie.geckolib.util.RenderUtils.*;
*///?} else {
import static software.bernie.geckolib.util.RenderUtil.*;
//?}

record MountHarness(ResourceLocation texture, ResourceLocation geometry) {
    private static final EnumMap<DraftHarness, MountHarness> MODELS = new EnumMap<>(DraftHarness.class);

    static MountHarness forMount(LivingEntity mount) {
        return MODELS.computeIfAbsent(DraftHarness.forMount(mount), fit -> new MountHarness(
                MinecraftVersionCompat.id(Siegeworks.MOD_ID, "textures/entity/" + fit.assetName + ".png"),
                MinecraftVersionCompat.id(Siegeworks.MOD_ID, "geo/" + fit.assetName + ".geo.json")));
    }

    void render(PoseStack poses, VertexConsumer buffer, int light) {
        var model = GeckoLibCache.getBakedModels().get(geometry);
        if (model == null) return;
        poses.pushPose();
        // Vanilla's animal layer has +Y down, with the ground at pixel 24.
        poses.translate(0, 1.5, 0);
        poses.mulPose(Axis.ZP.rotationDegrees(180));
        for (GeoBone bone : model.topLevelBones()) renderBone(poses, buffer, bone, light);
        poses.popPose();
    }

    private static void renderBone(PoseStack poses, VertexConsumer buffer, GeoBone bone, int light) {
        poses.pushPose();
        prepMatrixForBone(poses, bone);
        for (var cube : bone.getCubes()) {
            poses.pushPose();
            translateToPivotPoint(poses, cube);
            rotateMatrixAroundCube(poses, cube);
            translateAwayFromPivotPoint(poses, cube);
            HarnessMesh.draw(poses.last(), buffer, cube, 1.0F, light);
            poses.popPose();
        }
        for (GeoBone child : bone.getChildBones()) renderBone(poses, buffer, child, light);
        poses.popPose();
    }
}
