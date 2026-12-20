package me.mss1r.siegeworks.client.firearm;

import me.mss1r.axiomata.ballistics.particle.BallisticParticles;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.systems.RenderSystem;
import me.mss1r.siegeworks.gameplay.firearm.FirearmActions;
import me.mss1r.siegeworks.item.FirearmItem;
import me.mss1r.siegeworks.particle.SiegeworksParticles;
import me.mss1r.siegeworks.platform.MinecraftVersionCompat;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.client.Minecraft;
import net.minecraft.client.particle.ParticleEngine;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Ignition and shot effects anchored to the rendered weapon. */
final class FirearmEffects {
    private static final ResourceLocation GRAIN = MinecraftVersionCompat.id("minecraft", "textures/block/white_concrete.png");
    private static final ResourceLocation FLAME = MinecraftVersionCompat.id("minecraft", "textures/particle/flame.png");
    private static final ResourceLocation WISP = MinecraftVersionCompat.id("minecraft", "textures/particle/generic_3.png");
    private static final java.util.Map<LivingEntity, Long> emittedShots = new java.util.WeakHashMap<>();
    private FirearmEffects() {}

    static void render(LivingEntity owner, FirearmItem item, PoseStack weapon, MultiBufferSource buffers, float partialTick) {
        shot(owner, item, weapon);
        var tag = MinecraftVersionCompat.customData(owner.getMainHandItem());
        long actionAge = owner.level().getGameTime() - tag.getLong("FirearmActionStart");
        if (item.wheellock()) {
            float age = owner.level().getGameTime() - tag.getLong("FirearmShotAt") + partialTick;
            if (!tag.contains("FirearmShotAt") || age < 0 || age >= 4) return;
            Vector3f socket = FirearmMesh.INSTANCE.ignitionSocket(item.profile().getPath());
            if (socket == null) return;
            for (int i = 0; i < 6; i++) {
                float t = (age - i * .18F) / 3;
                if (t < 0 || t >= 1) continue;
                var point = new Vector3f(socket).add(.9F*t, (1+i%3)*t - t*t, (i-2.5F)*t*.55F);
                sprite(buffers, FLAME, weapon.last().pose().transformPosition(point.div(16)), .009F, 1-t);
            }
            return;
        }
        boolean burning = owner.isUsingItem() && tag.getString("FirearmAction").equals("FIRE")
                    && actionAge >= FirearmActions.HAND_CANNON_IGNITION_TICK
                    && actionAge < FirearmActions.HAND_CANNON_SHOT_TICK;
        if (!burning) return;
        Vector3f socket = FirearmMesh.INSTANCE.ignitionSocket(item.profile().getPath());
        if (socket == null) return;
        Vector3f ignition = weapon.last().pose().transformPosition(socket.add(0, .22F, 0).div(16));
        float time = owner.tickCount+partialTick;
        float flash = Math.max(0, 1 - (actionAge + partialTick - FirearmActions.HAND_CANNON_IGNITION_TICK) / 4F);
        sprite(buffers, FLAME, ignition, .016F + .017F * flash + .002F * (float) Math.sin(time * 1.7F), 1);
        if (flash > 0) {
            float t = 1 - flash;
            for (int i = -1; i <= 1; i++) {
                var spark = new Vector3f(ignition).add(.075F * t * i, (.14F - .045F * i) * t - .08F * t * t, 0);
                sprite(buffers, FLAME, spark, .008F, flash);
            }
        }
        for (int i=0;i<2;i++) {
            float age = ((time+i*8)%16)/16;
            Vector3f position = new Vector3f(ignition).add(.008F*(float)Math.sin(time*.13F+i),age*.055F,0);
            sprite(buffers, WISP, position, .009F + age * .015F, (1 - age) * .44F);
        }
    }

    // Draw the two short spills in the same space as the hands. World particles
    // would stay behind on a moving mount and ignore the first-person camera.
    static void powder(PoseStack pose, MultiBufferSource buffers, int light, FirearmAnimation.Part flask,
                       FirearmAnimation.Part weapon, boolean pan, float tick, String model) {
        boolean handPan = pan && model.equals("hand_cannon");
        if (flask.scale() < .5F || tick < (handPan ? 16 : 21) || tick > (pan ? 30 : 38)) return;
        var socket = FirearmMesh.INSTANCE.loadingSocket(model);
        if (socket == null) return;
        Vector3f target = pan ? FirearmMesh.INSTANCE.ignitionSocket(model) : new Vector3f(socket.muzzle());
        if (target == null) return;
        weapon.rotation().transform(target.mul(weapon.scale())).add(weapon.position());
        var mouth = flask.rotation().transform(new Vector3f(0, 3.1F * flask.scale(), 0)).add(flask.position());
        var view = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(pose.last().pose());
        view.transformPosition(mouth.div(16));
        view.transformPosition(target.div(16));
        var inverse = new Matrix4f(RenderSystem.getModelViewMatrix()).invert();
        var buffer = buffers.getBuffer(RenderType.entityCutoutNoCull(GRAIN));
        int count = pan ? 8 : 24;
        int firstTap = pan ? 5 : 14;
        float fall = pan ? 1.24F : 1.85F;
        for (int i = 0; i < count; i++) {
            float start;
            if (i < firstTap) start = (handPan ? 16.7F : pan ? 21.3F : 22) + i * .36F;
            else start = (handPan ? 25.2F : pan ? 25.9F : 30.5F) + (i - firstTap) * .44F;
            float t = (tick - start) / (fall + (i % 3) * .26F);
            if (t < 0 || t >= 1) continue;
            float spread = (pan ? .019F : .047F) * t * (1 - t);
            float x = mouth.x + (target.x - mouth.x) * t + ((i * 3 % 7) - 3) * spread * .32F;
            float y = mouth.y + (target.y - mouth.y) * t * (.38F + .62F * t);
            float z = mouth.z + (target.z - mouth.z) * t;
            float radius = .0032F + (i % 4) * .00068F;
            int shade = 32 + (i * 17 % 42);
            for (int v = 0; v < 4; v++) {
                float dx = v == 0 || v == 3 ? -radius : radius;
                float dy = v < 2 ? -radius : radius;
                //? if <1.21 {
                /*buffer.vertex(inverse,x+dx,y+dy,z).color(shade,shade,shade+4,255).uv(.5F,.5F)
                        .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(0,0,1).endVertex();
                *///?} else {
                buffer.addVertex(inverse,x+dx,y+dy,z).setColor(shade,shade,shade+4,255).setUv(.5F,.5F)
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(0,0,1);
                //?}
            }
        }
    }

    private static void shot(LivingEntity owner, FirearmItem item, PoseStack weapon) {
        var tag = MinecraftVersionCompat.customData(owner.getMainHandItem());
        if (!tag.contains("FirearmShotAt")) return;
        long fired = tag.getLong("FirearmShotAt");
        long age = owner.level().getGameTime() - fired;
        if (age < 0 || age > 5 || emittedShots.getOrDefault(owner, Long.MIN_VALUE) == fired) return;
        var socket = FirearmMesh.INSTANCE.loadingSocket(item.profile().getPath());
        if (socket == null) return;
        emittedShots.put(owner, fired);
        // The firing event is authoritative; the emitter uses the same muzzle
        // transform as the visible weapon, including the first-person view model.
        Minecraft minecraft = Minecraft.getInstance();
        var camera = minecraft.gameRenderer.getMainCamera();
        var viewToWorld = new org.joml.Quaternionf(camera.rotation());
        //? if <1.21 {
        /*// Camera's 1.20 basis looks along +Z; the renderer looks along -Z.
        viewToWorld.rotateY((float)Math.PI);
        *///?}
        // 1.21 keeps the camera rotation in RenderSystem's model-view matrix;
        // 1.20 carries it in the pose stack. Combine both before leaving view space.
        Matrix4f modelView = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(weapon.last().pose());
        Vec3 muzzle = camera.getPosition().add(vector(viewToWorld.transform(
                modelView.transformPosition(new Vector3f(socket.muzzle()).div(16)))));
        Vec3 forward = vector(viewToWorld.transform(modelView.transformDirection(new Vector3f(0, 0, 1)))).normalize();
        ParticleEngine particles = minecraft.particleEngine;
        Vec3 plume = forward.scale(SiegeworksParticles.muzzleScale(FirearmActions.caliber(item)));
        particles.createParticle(BallisticParticles.MUZZLE_PLUME.get(), muzzle.x, muzzle.y, muzzle.z,
                plume.x, plume.y, plume.z);

        Vector3f socketIgnition = FirearmMesh.INSTANCE.ignitionSocket(item.profile().getPath());
        if (socketIgnition != null) {
            Vec3 ignition = camera.getPosition().add(vector(viewToWorld.transform(
                    modelView.transformPosition(socketIgnition.div(16)))));
            spawn(particles, ParticleTypes.SMALL_FLAME, ignition, new Vec3(0, .035, 0), .65F, 3);
            spawn(particles, BallisticParticles.SMOKE.get(), ignition,
                    new Vec3(0, .014, 0), .48F, 16);
        }
    }

    private static Vec3 vector(Vector3f value) {
        return new Vec3(value.x, value.y, value.z);
    }

    private static void spawn(ParticleEngine particles, ParticleOptions type, Vec3 position, Vec3 velocity,
                              float scale, int lifetime) {
        var particle = particles.createParticle(type, position.x, position.y, position.z, velocity.x, velocity.y, velocity.z);
        if (particle != null) {
            particle.scale(scale);
            particle.setLifetime(lifetime);
        }
    }

    private static void sprite(MultiBufferSource buffers, ResourceLocation texture, Vector3f position, float radius, float alpha) {
        var buffer = buffers.getBuffer(RenderType.entityTranslucent(texture));
        Vector3f viewPosition = RenderSystem.getModelViewMatrix().transformPosition(new Vector3f(position));
        Matrix4f matrix=new Matrix4f(RenderSystem.getModelViewMatrix()).invert().translate(viewPosition);
        for (int i=0;i<4;i++) {
            float x=(i==0 || i==3) ? -radius : radius;
            float y=(i==0 || i==1) ? -radius : radius;
            float u=(i==0 || i==3) ? 0 : 1;
            float v=(i==0 || i==1) ? 1 : 0;
            //? if <1.21 {
            /*buffer.vertex(matrix,x,y,0).color(1F,1F,1F,alpha).uv(u,v)
                    .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT).normal(0,0,1).endVertex();
            *///?} else {
            buffer.addVertex(matrix,x,y,0).setColor(1F,1F,1F,alpha).setUv(u,v)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(0,0,1);
            //?}
        }
    }
}
