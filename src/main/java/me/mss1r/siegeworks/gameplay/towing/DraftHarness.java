package me.mss1r.siegeworks.gameplay.towing;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Centers of the modeled shaft loops, in pixels from the feet (X right, Y up, Z forward). */
public enum DraftHarness {
    HORSE("horse_harness", new Vec3(7, 17, 6)),
    CAMEL("camel_harness", new Vec3(9.5, 28, 11)),
    LLAMA("llama_harness", new Vec3(8, 18, 4));

    public final String assetName;
    private final Vec3 socket;

    DraftHarness(String assetName, Vec3 socket) {
        this.assetName = assetName;
        this.socket = socket;
    }

    public static DraftHarness forMount(LivingEntity mount) {
        EntityType<?> type = mount.getType();
        if (type == EntityType.CAMEL) return CAMEL;
        if (type == EntityType.LLAMA || type == EntityType.TRADER_LLAMA) return LLAMA;
        return HORSE;
    }

    /** Entity-world axes at yaw zero face +Z. Vanilla model boxes face -Z. */
    public TowShafts.Pair shaftSeats(LivingEntity mount, float partialTick, double halfHeight) {
        EntityType<?> type = mount.getType();
        // Vanilla scales the entire render layer, including the harness.
        float breedScale = 1.0F;
        if (type == EntityType.HORSE) breedScale = 1.1F;
        else if (type == EntityType.DONKEY) breedScale = 0.87F;
        else if (type == EntityType.MULE) breedScale = 0.92F;
        double scale = breedScale * mount.getScale();
        // The opening extends 1.34 model pixels below its center. The timber bears on
        // the lower strap, with 0.06 pixel of compression to avoid coincident faces.
        Vec3 right = socket.add(0, -1.40D, 0).scale(scale / 16.0D).add(0, halfHeight, 0);
        float yaw = -Mth.rotLerp(partialTick, mount.yBodyRotO, mount.yBodyRot) * Mth.DEG_TO_RAD;
        // LivingEntityRenderer places the layer origin at 1.501, MountHarness at 1.5.
        Vec3 feet = mount.getPosition(partialTick).add(0, 0.001D * scale, 0);
        return new TowShafts.Pair(feet.add(right.multiply(-1, 1, 1).yRot(yaw)),
                feet.add(right.yRot(yaw)));
    }
}
