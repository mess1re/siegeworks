package me.mss1r.siegeworks.gametest;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.logging.LogUtils;
import me.mss1r.siegeworks.client.harness.TowShaftRenderer;
import me.mss1r.siegeworks.entity.base.AbstractSiegeEntity;
import me.mss1r.siegeworks.registry.SiegeworksEntities;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.horse.Horse;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import software.bernie.geckolib.renderer.GeoEntityRenderer;

import java.lang.reflect.Proxy;

/** Compare emitted yoke vertices with the original horse layer, including the native horse renderer's scale. */
public final class HarnessPlacementClientProbe {
    public static boolean verify(AbstractSiegeEntity example) {
        var mc = Minecraft.getInstance();
        var level = mc.level;
        Horse horse = EntityType.HORSE.create(level);
        var legacy = SiegeworksEntities.ARCBALLISTA_ENTITY.get().create(level);
        AbstractSiegeEntity cart = (AbstractSiegeEntity)example.getType().create(level);
        if (!horse.startRiding(legacy, true)) throw new IllegalStateException("Cannot create reference harness");
        double distance = -cart.towingProfile().mountOffset().z;
        horse.setPos(0, 0, distance);
        horse.setYRot(0); horse.yBodyRot = horse.yBodyRotO = horse.yHeadRot = horse.yHeadRotO = 0;
        horse.setOldPosAndRot();
        cart.setPos(0, 0, 0); cart.applyClientPredictedYaw(0); cart.setOldPosAndRot();
        cart.syncArticulatedMount(horse.getUUID(), horse.getId());

        Capture original = new Capture();
        PoseStack nativePose = new PoseStack();
        nativePose.translate(0, 0, distance);
        @SuppressWarnings("unchecked") var horseRenderer = (EntityRenderer<Horse>)mc.getEntityRenderDispatcher().getRenderer(horse);
        horseRenderer.render(horse, 0, 0, nativePose, original.buffers(), 15728880);

        Capture current = new Capture();
        PoseStack cartPose = new PoseStack();
        var renderer = (GeoEntityRenderer<?>)mc.getEntityRenderDispatcher().getRenderer(cart);
        try {
            //? if forge {
            /*var method = GeoEntityRenderer.class.getDeclaredMethod("applyRotations", Entity.class,
                    PoseStack.class, float.class, float.class, float.class);
            method.setAccessible(true);
            method.invoke(renderer, cart, cartPose, 0F, 0F, 0F);
            *///?} else {
            var method = GeoEntityRenderer.class.getDeclaredMethod("applyRotations", Entity.class,
                    PoseStack.class, float.class, float.class, float.class, float.class);
            method.setAccessible(true);
            method.invoke(renderer, cart, cartPose, 0F, 0F, 0F, cart.getScale());
            //?}
        } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); }
        cartPose.translate(0, .01, 0);
        TowShaftRenderer.renderArticulated(cartPose, current.buffers(), cart, horse, 0, 15728880);
        horse.stopRiding();
        double error = 0;
        for (int i = 0; i < 3; i++) {
            error = Math.max(error, Math.abs(original.min[i] - current.min[i]));
            error = Math.max(error, Math.abs(original.max[i] - current.max[i]));
        }
        boolean passed = original.count > 0 && original.count == current.count && error < 1E-4;
        LogUtils.getLogger().info("HARNESS_PLACEMENT {} type={} originalVertices={} vertices={} error={}",
                passed ? "PASS" : "FAIL", cart.getType(), original.count, current.count, error);
        return passed;
    }

    private static final class Capture {
        private final double[] min = {Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY};
        private final double[] max = {Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY};
        private int count;

        private MultiBufferSource buffers() {
            VertexConsumer ignored = consumer(false), captured = consumer(true);
            return type -> type.toString().contains("horse_harness.png") ? captured : ignored;
        }

        private VertexConsumer consumer(boolean capture) {
            return (VertexConsumer)Proxy.newProxyInstance(VertexConsumer.class.getClassLoader(), new Class<?>[]{VertexConsumer.class},
                    (proxy, method, args) -> {
                        if (capture && (method.getName().equals("vertex") || method.getName().equals("addVertex"))) {
                            Vector3f point = null;
                            if (args.length >= 3 && args[0] instanceof Number x && args[1] instanceof Number y && args[2] instanceof Number z)
                                point = new Vector3f(x.floatValue(), y.floatValue(), z.floatValue());
                            else if (args.length >= 4 && args[0] instanceof Matrix4f matrix)
                                point = matrix.transformPosition(new Vector3f(((Number)args[1]).floatValue(), ((Number)args[2]).floatValue(), ((Number)args[3]).floatValue()));
                            if (point != null) {
                                for (int i = 0; i < 3; i++) { min[i] = Math.min(min[i], point.get(i)); max[i] = Math.max(max[i], point.get(i)); }
                                count++;
                            }
                        }
                        if (method.getName().equals("hashCode")) return System.identityHashCode(proxy);
                        if (method.getName().equals("equals")) return proxy == args[0];
                        if (method.getName().equals("toString")) return "HarnessVertexCapture";
                        return method.getReturnType() == void.class ? null : proxy;
                    });
        }
    }
}
