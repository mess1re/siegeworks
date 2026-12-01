package me.mss1r.siegeworks.gameplay.towing;

import net.minecraft.world.entity.Entity;

/** An attached animal occupies a draft slot. Other passengers return -1. */
public interface DraftVehicle {
    int getTowingMountSlot(Entity passenger);
}
