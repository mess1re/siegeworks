package me.mss1r.siegeworks.client.projectile;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import me.mss1r.siegeworks.entity.projectile.AbstractBoltProjectile;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;

/** Client-loaded bolts indexed by their current attachment, rather than searched for during rendering. */
public final class ClientBoltAttachments {
    private static Level level;
    private static final Map<AbstractBoltProjectile, Integer> BOLTS = new IdentityHashMap<>();
    private static final Map<Integer, List<AbstractBoltProjectile>> TARGETS = new HashMap<>();

    private ClientBoltAttachments() {}

    public static void track(Entity entity) {
        if (!(entity instanceof AbstractBoltProjectile bolt)) return;
        if (level != bolt.level()) {
            clear();
            level = bolt.level();
        }
        if (BOLTS.putIfAbsent(bolt, -1) == null) update(bolt, -1);
    }

    public static void tick(Level activeLevel) {
        if (level != activeLevel) {
            clear();
            return;
        }
        Iterator<Map.Entry<AbstractBoltProjectile, Integer>> iterator = BOLTS.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            var bolt = entry.getKey();
            if (bolt.isRemoved() || level.getEntity(bolt.getId()) != bolt) {
                removeTarget(bolt, entry.getValue());
                iterator.remove();
            } else {
                update(bolt, entry.getValue());
            }
        }
    }

    private static void update(AbstractBoltProjectile bolt, int previous) {
        int target = bolt.getAttachedTargetId();
        if (target == previous) return;
        removeTarget(bolt, previous);
        if (target >= 0) TARGETS.computeIfAbsent(target, id -> new ArrayList<>()).add(bolt);
        BOLTS.put(bolt, target);
    }

    private static void removeTarget(AbstractBoltProjectile bolt, int target) {
        List<AbstractBoltProjectile> bolts = TARGETS.get(target);
        if (bolts != null) {
            bolts.remove(bolt);
            if (bolts.isEmpty()) TARGETS.remove(target);
        }
    }

    public static List<AbstractBoltProjectile> forTarget(LivingEntity target) {
        return level == target.level() ? TARGETS.getOrDefault(target.getId(), List.of()) : List.of();
    }

    public static void clear() {
        BOLTS.clear();
        TARGETS.clear();
        level = null;
    }
}
