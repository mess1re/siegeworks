package me.mss1r.siegeworks.client.harness;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.GeoCube;
import software.bernie.geckolib.cache.object.GeoQuad;
import software.bernie.geckolib.cache.object.GeoVertex;

final class HarnessMesh {
    private HarnessMesh() {}

    static float timberLength(GeoCube timber) {
        return (float) (timber.size().y / 16.0D + 2.0D * timber.inflate());
    }

    static void draw(PoseStack.Pose pose, VertexConsumer buffer, GeoCube cube, float along, int light) {
        for (GeoQuad face : cube.quads()) {
            if (face == null) continue;
            if (along != 1 && face.direction().getAxis() != Direction.Axis.Y) {
                drawTimberSide(pose, buffer, cube, face, along, light);
                continue;
            }
            for (GeoVertex corner : face.vertices()) {
                Vector3f point = corner.position();
                vertex(pose, buffer, point.x, point.y * along, point.z,
                        corner.texU(), corner.texV(), face.normal(), light);
            }
        }
    }

    // The timber starts at y=0. Repeat the authored side at its native pixel density.
    private static void drawTimberSide(PoseStack.Pose pose, VertexConsumer buffer, GeoCube timber,
                                       GeoQuad face, float along, int light) {
        float height = timberLength(timber);
        float rootV = face.vertices()[0].texV();
        for (GeoVertex corner : face.vertices()) {
            if (corner.position().y == 0) {
                rootV = corner.texV();
                break;
            }
        }
        for (int repeat = 0; repeat < along; repeat++) {
            float fraction = Math.min(1, along - repeat);
            for (GeoVertex corner : face.vertices()) {
                Vector3f point = corner.position();
                float v = rootV + (corner.texV() - rootV) * fraction;
                vertex(pose, buffer, point.x, repeat * height + point.y * fraction, point.z,
                        corner.texU(), v, face.normal(), light);
            }
        }
    }

    private static void vertex(PoseStack.Pose pose, VertexConsumer buffer, float x, float y, float z,
                               float u, float v, Vector3f normal, int light) {
        //? if <1.21 {
        /*buffer.vertex(pose.pose(), x, y, z).color(255, 255, 255, 255).uv(u, v)
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light)
                .normal(pose.normal(), normal.x, normal.y, normal.z).endVertex();
        *///?} else {
        buffer.addVertex(pose.pose(), x, y, z).setColor(-1).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, normal.x, normal.y, normal.z);
        //?}
    }
}
