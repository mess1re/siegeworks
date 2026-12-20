package me.mss1r.siegeworks.client.firearm;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import me.mss1r.siegeworks.platform.MinecraftVersionCompat;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import org.joml.Vector3f;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Baked local-space quads; original UVs and resource-pack textures are retained. */
public final class FirearmMesh implements ResourceManagerReloadListener {
    public static final FirearmMesh INSTANCE = new FirearmMesh();
    private record Quad(float[][] vertices, Vector3f normal) {}
    public record LoadingSocket(Vector3f muzzle, float diameter) {}
    private record Model(ResourceLocation texture, Map<String,List<Quad>> parts, LoadingSocket loading, Vector3f ignition, Vector3f groundOrigin) {}
    private record PalmFit(org.joml.Matrix4f transform, float offset) {}
    public record GripSegment(Vector3f start, Vector3f end) {}
    private record GripKey(String model, String part, float x) {}
    private final Map<String, Model> models = new HashMap<>();
    private final Map<String, List<PalmFit>> palmFits = new HashMap<>();
    private final Map<GripKey, List<GripSegment>> gripRails = new HashMap<>();

    static String flaskModel(net.minecraft.world.item.ItemStack stack) {
        if (stack.is(me.mss1r.siegeworks.registry.SiegeworksItems.POWDER_FLASK_COPPER.get())) return "powder_flask_copper";
        return stack.is(me.mss1r.siegeworks.registry.SiegeworksItems.POWDER_FLASK_DUSK.get())
                ? "powder_flask_dusk" : "powder_flask";
    }

    @Override public void onResourceManagerReload(ResourceManager manager) {
        models.clear();
        palmFits.clear();
        gripRails.clear();
        for (String name : List.of("hand_cannon", "arquebus", "powder_flask", "powder_flask_dusk")) {
            ResourceLocation id = MinecraftVersionCompat.id("siegeworks", "models/firearm/" + name + ".json");
            try (var reader = manager.getResourceOrThrow(id).openAsReader()) {
                var root = JsonParser.parseReader(reader).getAsJsonObject();
                Map<String,List<Quad>> parts = new HashMap<>();
                for (var part : root.getAsJsonArray("parts")) {
                  List<Quad> quads = new ArrayList<>();
                  for (var face : part.getAsJsonObject().getAsJsonArray("quads")) {
                    float[][] vertices = new float[4][5];
                    for (int i = 0; i < 4; i++) for (int j = 0; j < 5; j++) vertices[i][j] = face.getAsJsonArray().get(i).getAsJsonArray().get(j).getAsFloat();
                    Vector3f a = point(vertices[1]).sub(point(vertices[0]));
                    Vector3f b = point(vertices[2]).sub(point(vertices[0]));
                    Vector3f normal = a.cross(b);
                    if (normal.lengthSquared() > 1e-12F) quads.add(new Quad(vertices, normal.normalize()));
                  }
                  parts.computeIfAbsent(part.getAsJsonObject().get("name").getAsString(),ignored->new ArrayList<>()).addAll(quads);
                }
                LoadingSocket socket = null;
                if (root.has("loading")) {
                    var loading = root.getAsJsonObject("loading");
                    var muzzle = loading.getAsJsonArray("muzzle");
                    socket = new LoadingSocket(new Vector3f(muzzle.get(0).getAsFloat(), muzzle.get(1).getAsFloat(), muzzle.get(2).getAsFloat()),
                            loading.get("boreDiameter").getAsFloat());
                }
                var ign = root.getAsJsonArray("ignition");
                Vector3f ignition = ign == null ? null : new Vector3f(ign.get(0).getAsFloat(),ign.get(1).getAsFloat(),ign.get(2).getAsFloat());
                Vector3f low = new Vector3f(Float.POSITIVE_INFINITY), high = new Vector3f(Float.NEGATIVE_INFINITY);
                for (var quads : parts.values()) for (var quad : quads) for (float[] vertex : quad.vertices) {
                    low.min(point(vertex)); high.max(point(vertex));
                }
                Vector3f groundOrigin = new Vector3f((low.x+high.x)/2, low.y, (low.z+high.z)/2).div(16);
                var mesh = Map.copyOf(parts);
                models.put(name, new Model(MinecraftVersionCompat.id("siegeworks", "textures/item/" + name + ".png"), mesh, socket, ignition, groundOrigin));
                if (name.equals("powder_flask")) {
                    models.put("powder_flask_copper", new Model(MinecraftVersionCompat.id("siegeworks", "textures/item/powder_flask_copper.png"),
                            mesh, socket, ignition, groundOrigin));
                }
            } catch (Exception exception) {
                me.mss1r.siegeworks.Siegeworks.LOG.error("Cannot load firearm model {}", id, exception);
            }
        }
    }

    private static Vector3f point(float[] p) { return new Vector3f(p[0], p[1], p[2]); }

    public LoadingSocket loadingSocket(String name) {
        Model model = models.get(name);
        return model == null ? null : model.loading;
    }

    public Vector3f ignitionSocket(String name) {
        Model model = models.get(name);
        return model == null || model.ignition == null ? null : new Vector3f(model.ignition);
    }

    /** Move a viewmodel fist out to the palm surface, including the sleeve's quarter-pixel shell. */
    public float palmOffset(String name, org.joml.Matrix4f weaponToGrip) {
        Model model = models.get(name);
        if (model == null) return 0;
        var fits = palmFits.computeIfAbsent(name, ignored -> new ArrayList<>(2));
        for (PalmFit fit : fits) if (fit.transform.equals(weaponToGrip, 1e-5F)) return fit.offset;
        float furthest = Float.NEGATIVE_INFINITY;
        for (var quads : model.parts.values()) for (Quad quad : quads) {
            var polygon = new ArrayList<Vector3f>(4);
            for (float[] vertex : quad.vertices) {
                polygon.add(weaponToGrip.transformPosition(point(vertex)));
            }
            // In fist space the whole arm lies within this rectangle. Clipping
            // faces, rather than testing vertices, also catches long barrel faces.
            polygon = clipGrip(polygon, 0, -2.25F, true);
            polygon = clipGrip(polygon, 0, 2.25F, false);
            polygon = clipGrip(polygon, 1, -1.25F, true);
            polygon = clipGrip(polygon, 1, 11.25F, false);
            for (Vector3f point : polygon) furthest = Math.max(furthest, point.z);
        }
        float offset = Math.max(0, furthest + 2.3F);
        if (fits.size() == 2) fits.remove(0);
        fits.add(new PalmFit(new org.joml.Matrix4f(weaponToGrip), offset));
        return offset;
    }

    private static ArrayList<Vector3f> clipGrip(ArrayList<Vector3f> polygon, int axis,
                                               float bound, boolean above) {
        var result = new ArrayList<Vector3f>(polygon.size() + 1);
        for (int i = 0; i < polygon.size(); i++) {
            Vector3f a = polygon.get(i), b = polygon.get((i + 1) % polygon.size());
            boolean aInside = above ? a.get(axis) >= bound : a.get(axis) <= bound;
            boolean bInside = above ? b.get(axis) >= bound : b.get(axis) <= bound;
            if (aInside) result.add(a);
            if (aInside != bInside) {
                result.add(new Vector3f(a).lerp(b, (bound - a.get(axis)) / (b.get(axis) - a.get(axis))));
            }
        }
        return result;
    }

    public List<GripSegment> gripRail(String name, String part, float x) {
        return gripRails.computeIfAbsent(new GripKey(name, part, x), key -> {
            Model model = models.get(name);
            if (model == null) return List.of();
            var segments = new ArrayList<GripSegment>();
            for (Quad quad : model.parts.getOrDefault(part, List.of())) {
                for (int[] indices : new int[][]{{0, 1, 2}, {0, 2, 3}}) {
                    Vector3f a = point(quad.vertices[indices[0]]), b = point(quad.vertices[indices[1]]),
                            c = point(quad.vertices[indices[2]]);
                    if (new Vector3f(b).sub(a).cross(new Vector3f(c).sub(a)).y >= -1e-7F) continue;
                    Vector3f[] triangle = {a, b, c};
                    var hits = new ArrayList<Vector3f>(3);
                    for (int i = 0; i < 3; i++) {
                        Vector3f p = triangle[i], q = triangle[(i + 1) % 3];
                        if (Math.abs(p.x - x) < 1e-6F) hits.add(new Vector3f(p));
                        if ((p.x - x) * (q.x - x) < 0) hits.add(new Vector3f(p).lerp(q, (x - p.x) / (q.x - p.x)));
                    }
                    for (int i = 0; i < hits.size(); i++) for (int j = i + 1; j < hits.size(); j++) {
                        if (hits.get(i).distanceSquared(hits.get(j)) > 1e-8F) {
                            segments.add(new GripSegment(hits.get(i), hits.get(j)));
                        }
                    }
                }
            }
            return List.copyOf(segments);
        });
    }

    public void alignGround(String name, PoseStack poses) {
        Model model = models.get(name);
        if (model != null) {
            var origin = model.groundOrigin;
            poses.translate(-origin.x, -origin.y, -origin.z);
        }
    }

    public void renderIcon(String name, PoseStack poses, MultiBufferSource buffers, int light, int overlay, boolean stored) {
        Model model = models.get(name);
        if (model == null) return;
        var rotation = new org.joml.Quaternionf().rotationZ((float)Math.toRadians(-45))
                .rotateY((float)Math.toRadians(-65));
        Vector3f low = new Vector3f(Float.POSITIVE_INFINITY), high = new Vector3f(Float.NEGATIVE_INFINITY);
        for (var quads : model.parts.values()) for (var quad : quads) for (float[] vertex : quad.vertices) {
            Vector3f point = rotation.transform(point(vertex));
            low.min(point); high.max(point);
        }
        Vector3f center = new Vector3f(low).add(high).mul(.5F);
        float scale = 14F / Math.max(high.x-low.x, high.y-low.y);
        poses.scale(scale,scale,scale);
        poses.translate(-center.x/16,-center.y/16,-center.z/16);
        poses.mulPose(rotation);
        render(name, poses, buffers, light, overlay, part -> visibleAtRest(part, stored));
    }

    public void render(String name, PoseStack poses, MultiBufferSource buffers, int light, int overlay) {
        render(name,poses,buffers,light,overlay,part -> visibleAtRest(part, false));
    }

    public void render(String name, PoseStack poses, MultiBufferSource buffers, int light, int overlay,
                       java.util.function.Predicate<String> visiblePart) {
        render(name, poses, buffers, light, overlay, visiblePart, Map.of());
    }

    void renderRamrod(PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        // Both the item and the reload clips use the heel of the rod as their origin.
        pose.pushPose();
        pose.translate(0, -.09F / 16, 3.55F / 16);
        render("arquebus", pose, buffers, light, overlay, "ramrod_detail"::equals);
        pose.popPose();
    }

    static boolean visibleAtRest(String part, boolean stored) {
        return !part.equals("winding_key") && (stored || !part.equals("ramrod_detail"));
    }

    void render(String name, PoseStack poses, MultiBufferSource buffers, int light, int overlay,
                java.util.function.Predicate<String> visiblePart, Map<String, FirearmAnimation.Part> transforms) {
        Model model = models.get(name);
        if (model == null) return;
        VertexConsumer buffer = buffers.getBuffer(RenderType.entityCutoutNoCull(model.texture));
        for (var part : model.parts.entrySet()) {
          if(!visiblePart.test(part.getKey())) continue;
          var motion = transforms.isEmpty() ? null : transforms.get(switch (part.getKey()) {
              case "dog", "holder_arm", "link_upper_pin", "link_lower_pin" -> "holder";
              case "wheel_shaft", "steel_wheel", "brass_disc" -> "wheel_rotation";
              case "pan_cover" -> "pan_lid";
              case "winding_key" -> "key";
              case "trigger" -> "trigger_motion";
              default -> part.getKey();
          });
          if (motion != null) {
              if (motion.scale() < .001F) continue;
              poses.pushPose();
              FirearmAnimation.transform(poses, motion);
          }
          var pose = poses.last();
          for (Quad quad : part.getValue()) {
            Vector3f n = pose.normal().transform(new Vector3f(quad.normal));
            for (float[] v : quad.vertices) {
                //? if <1.21 {
                /*buffer.vertex(pose.pose(), v[0] / 16, v[1] / 16, v[2] / 16)
                        .color(255,255,255,255).uv(v[3],v[4]).overlayCoords(overlay).uv2(light)
                        .normal(n.x,n.y,n.z).endVertex();
                *///?} else {
                buffer.addVertex(pose.pose(), v[0] / 16, v[1] / 16, v[2] / 16)
                        .setColor(255,255,255,255).setUv(v[3],v[4]).setOverlay(overlay).setLight(light)
                        .setNormal(n.x,n.y,n.z);
                //?}
            }
          }
          if (motion != null) poses.popPose();
        }
    }
}
