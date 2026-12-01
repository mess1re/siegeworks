package me.mss1r.siegeworks.integration;

import dev.architectury.platform.Platform;
import me.mss1r.axiomata.ballistics.ImpactReactions;
import me.mss1r.siegeworks.Siegeworks;
import me.mss1r.siegeworks.platform.MinecraftVersionCompat;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import static me.mss1r.axiomata.ballistics.ImpactReactions.Result.*;

/** Mod API names are resolved once, so optional Forge and NeoForge APIs never enter the shared class signature. */
public final class RagdollCompat {
    private RagdollCompat() {}
    @FunctionalInterface private interface Factory { ImpactReactions.Handler create() throws ReflectiveOperationException; }

    public static void register() {
        install("visceral", RagdollCompat::visceral);
        install("sable_player_ragdoll", RagdollCompat::sable);
    }

    private static void install(String mod, Factory factory) {
        if (!Platform.isModLoaded(mod)) return;
        try {
            ImpactReactions.Handler handler = factory.create();
            ImpactReactions.register(MinecraftVersionCompat.id(Siegeworks.MOD_ID, mod), new ImpactReactions.Handler() {
                private boolean failed;
                public ImpactReactions.Result react(ImpactReactions.Impact impact) {
                    if (failed) return PASS;
                    try { return handler.react(impact); }
                    catch (ApiFailure failure) {
                        failed = true;
                        Siegeworks.LOG.warn("Disabling {} impact reactions: its ragdoll API call failed", mod, failure.getCause());
                        return PASS;
                    }
                }
            });
        } catch (ReflectiveOperationException | LinkageError failure) {
            Siegeworks.LOG.warn("Unable to enable {} impact reactions with this mod version", mod, failure);
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static ImpactReactions.Handler visceral() throws ReflectiveOperationException {
        Class<?> hits = Class.forName("dev.tomer.visceral.hit.HitInfo");
        Class<? extends Enum> kind = (Class<? extends Enum>) Class.forName("dev.tomer.visceral.hit.HitKind");
        Class<? extends Enum> hint = (Class<? extends Enum>) Class.forName("dev.tomer.visceral.hit.PartHint");
        Object crush = Enum.valueOf(kind, "CRUSH"), blast = Enum.valueOf(kind, "EXPLOSION"), none = Enum.valueOf(hint, "NONE");
        Constructor<?> hit = hits.getConstructor(Vec3.class, Vec3.class, Vec3.class, kind, hint, float.class, float.class, float.class);
        Class<?> knockdowns = Class.forName("dev.tomer.visceral.hit.Knockdowns");
        Method isDowned = knockdowns.getMethod("isDowned", Entity.class);
        Method react = knockdowns.getMethod("onServerHit", LivingEntity.class, hits, float.class, double.class);
        return impact -> {
            if ((boolean) call(isDowned, impact.target())) return POSE;
            Object info;
            try {
                info = hit.newInstance(impact.position(), impact.velocityChangeMps().normalize(), null,
                        impact.kind() == ImpactReactions.Kind.BLAST ? blast : crush, none, 0f, 0f, 0f);
            } catch (ReflectiveOperationException e) { throw new ApiFailure(e); }
            call(react, impact.target(), info, 0f, impact.velocityChangeMps().length());
            // Visceral owns the fallen pose, while the common solver supplies the entity's physical motion.
            return (boolean) call(isDowned, impact.target()) ? POSE : PASS;
        };
    }

    private static ImpactReactions.Handler sable() throws ReflectiveOperationException {
        Class<?> api = Class.forName("dev.leo.sableplayerragdoll.api.RagdollAPI");
        Method playerDown = api.getMethod("isRagdolled", ServerPlayer.class);
        Method mobDown = api.getMethod("isMobRagdolled", LivingEntity.class);
        Method playerLaunch = api.getMethod("launch", ServerPlayer.class, Vec3.class);
        Method mobLaunch = api.getMethod("launchMob", ServerLevel.class, LivingEntity.class, Vec3.class);
        return impact -> {
            Vec3 velocity = impact.target().getDeltaMovement().scale(20).add(impact.velocityChangeMps());
            if (impact.target() instanceof ServerPlayer player) {
                if ((boolean) call(playerDown, player)) return MOTION;
                call(playerLaunch, player, velocity);
                // Player launch can wait asynchronously for its initial pose.
                return POSE;
            }
            if ((boolean) call(mobDown, impact.target())) return MOTION;
            return call(mobLaunch, impact.level(), impact.target(), velocity) != null ? MOTION : PASS;
        };
    }

    private static Object call(Method method, Object... args) {
        try { return method.invoke(null, args); }
        catch (ReflectiveOperationException e) { throw new ApiFailure(e); }
    }

    private static final class ApiFailure extends RuntimeException {
        ApiFailure(ReflectiveOperationException cause) { super(cause); }
    }
}
