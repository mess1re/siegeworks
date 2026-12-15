package me.mss1r.siegeworks.api;

import java.util.UUID;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.world.level.Level;

public final class SiegeRelations {
    private SiegeRelations() {}

    /** DEFAULT falls back to scoreboard teams and alliances. Neutral parties cannot operate or capture. */
    public enum Side { DEFAULT, FRIENDLY, NEUTRAL, HOSTILE }

    @FunctionalInterface
    public interface Resolver {
        Side resolve(Level level, UUID actor, UUID owner);
    }

    private static final List<Resolver> resolvers = new CopyOnWriteArrayList<>();

    public static boolean hasResolvers() { return !resolvers.isEmpty(); }

    /** Register on startup. Hostile overrides neutral, which overrides friendly. */
    public static void register(Resolver resolver) {
        resolvers.add(java.util.Objects.requireNonNull(resolver));
    }

    public static Side query(Level level, UUID actor, UUID owner) {
        Side result = Side.DEFAULT;
        for (var listener : resolvers) {
            var next = listener.resolve(level, actor, owner);
            if (next == Side.HOSTILE) return next;
            if (next == Side.NEUTRAL || next == Side.FRIENDLY && result == Side.DEFAULT) result = next;
        }
        return result;
    }
}
