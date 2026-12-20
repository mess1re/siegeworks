package me.mss1r.siegeworks.gameplay.firearm;

import me.mss1r.siegeworks.platform.MinecraftVersionCompat;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

public final class FirearmStack {
    private static final String KEY = "Firearm";
    private FirearmStack() {}

    public static FirearmLoad load(ItemStack stack) {
        CompoundTag data = MinecraftVersionCompat.customData(stack).getCompound(KEY);
        FirearmLoad.Charge charge;
        try { charge = FirearmLoad.Charge.valueOf(data.getString("Charge")); }
        catch (IllegalArgumentException exception) { charge = FirearmLoad.Charge.EMPTY; }
        boolean wound = charge == FirearmLoad.Charge.PRIMING || charge == FirearmLoad.Charge.PRIMED
                || charge == FirearmLoad.Charge.READY && (data.getBoolean("Wound") || data.getBoolean("MatchLit"));
        // Older saves used READY for both a seated ball and a fully loaded arquebus.
        if (charge == FirearmLoad.Charge.READY && !wound
                && stack.getItem() instanceof me.mss1r.siegeworks.item.FirearmItem gun && gun.wheellock()) {
            charge = FirearmLoad.Charge.RAMMED;
        }
        return new FirearmLoad(charge, wound);
    }

    public static boolean hasRod(ItemStack stack) {
        return MinecraftVersionCompat.customData(stack).getCompound(KEY).contains("Ramrod");
    }

    public static ItemStack rod(ItemStack stack, LivingEntity owner) {
        var data = MinecraftVersionCompat.customData(stack).getCompound(KEY);
        return data.contains("Ramrod") ? MinecraftVersionCompat.readItem(data.getCompound("Ramrod"),
                owner.level().registryAccess()) : ItemStack.EMPTY;
    }

    static void setRod(ItemStack stack, LivingEntity owner, ItemStack rod) {
        MinecraftVersionCompat.editCustomData(stack, root -> {
            var data = root.getCompound(KEY);
            if (rod.isEmpty()) data.remove("Ramrod");
            else data.put("Ramrod", MinecraftVersionCompat.writeItem(rod, owner.level().registryAccess()));
            root.put(KEY, data);
        });
    }

    public static void save(ItemStack stack, FirearmLoad load) {
        MinecraftVersionCompat.editCustomData(stack, root -> {
            CompoundTag data = root.getCompound(KEY);
            data.putString("Charge", load.charge().name());
            data.remove("MatchShots");
            data.remove("MatchLit");
            data.putBoolean("Wound", load.wound());
            root.put(KEY, data);
        });
    }
}
