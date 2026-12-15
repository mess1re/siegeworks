package me.mss1r.siegeworks.api;

import dev.architectury.event.Event;
import dev.architectury.event.EventFactory;
import java.util.UUID;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Server events. FIRED means the action started, including a ram swing. A volley counts once.
 * For construction stages and completion use Axiomata's BlueprintEvents.STAGE_BUILT and BUILT.
 */
public final class SiegeEvents {
    private SiegeEvents() {}

    /** One notification per resolved contact. Velocities are in blocks per tick. */
    public static final Event<ImpactListener> PROJECTILE_IMPACT = EventFactory.createLoop();

    public enum Outcome { RICOCHET, PENETRATED, EMBEDDED, STOPPED }

    public record ProjectileImpact(Entity projectile, HitResult hit, Outcome outcome, Vec3 incoming, Vec3 outgoing) {}

    @FunctionalInterface
    public interface ImpactListener { void accept(ProjectileImpact impact); }

    public static final Event<BounceListener> RICOCHET = EventFactory.createLoop();

    @FunctionalInterface
    public interface BounceListener {
        void bounced(Entity projectile, HitResult hit, Vec3 incoming, Vec3 outgoing);
    }

    public static final Event<Listener> PLACED = EventFactory.createLoop();
    public static final Event<Check> FIRE_CHECK = EventFactory.createLoop();
    public static final Event<Listener> FIRED = EventFactory.createLoop();
    public static final Event<Check> CAPTURE_CHECK = EventFactory.createLoop();
    public static final Event<Listener> CAPTURED = EventFactory.createLoop();
    public static final Event<Listener> DESTROYED = EventFactory.createLoop();

    /** During capture the owner is the previous owner. The actor can be a recruit. */
    public record Action(Entity engine, @Nullable Entity actor, @Nullable UUID owner, @Nullable UUID captor) {}

    public static final class Request {
        private final Action action;
        private boolean allowed = true;

        public Request(Action action) { this.action = action; }
        public Action action() { return action; }
        public void deny() { allowed = false; }
        public boolean allowed() { return allowed; }
    }

    @FunctionalInterface
    public interface Listener { void accept(Action action); }
    @FunctionalInterface
    public interface Check { void check(Request request); }
}
