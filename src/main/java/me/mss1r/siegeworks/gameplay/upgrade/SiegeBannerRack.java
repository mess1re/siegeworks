package me.mss1r.siegeworks.gameplay.upgrade;

import me.mss1r.siegeworks.platform.MinecraftVersionCompat;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.BannerItem;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

public final class SiegeBannerRack {
    private static final String TAG_ITEM = "Item";
    private static final String TAG_SLOT = "Slot";

    private final String bannersTag;
    private final Host host;
    private final List<ItemStack> banners;
    private CompoundTag lastSync;

    public SiegeBannerRack(Entity entity, EntityDataAccessor<CompoundTag> key, int slots, String bannersTag) {
        this(new EntityBanners(entity, key), slots, bannersTag);
    }

    public SiegeBannerRack(Host host, int slots, String bannersTag) {
        this.bannersTag = bannersTag;
        this.host = host;
        banners = new ArrayList<>(slots);
        for (int slot = 0; slot < slots; slot++) {
            banners.add(ItemStack.EMPTY);
        }
    }

    public int size() {
        return banners.size();
    }

    public boolean isFull() {
        refreshClientSlots();
        return banners.stream().noneMatch(ItemStack::isEmpty);
    }

    public ItemStack get(int slot) {
        if (slot < 0 || slot >= banners.size()) {
            return ItemStack.EMPTY;
        }
        refreshClientSlots();
        return banners.get(slot);
    }

    private void refreshClientSlots() {
        if (!host.clientSide()) return;
        // synchronize() replaces the whole tag. Decode it once even if we draw several slots per frame.
        CompoundTag sync = host.synchronizedData();
        if (sync != lastSync) {
            readSlots(sync);
            lastSync = sync;
        }
    }

    public int install(ItemStack source) {
        if (!(source.getItem() instanceof BannerItem)) return -1;
        for (int slot = 0; slot < banners.size(); slot++) {
            if (banners.get(slot).isEmpty()) {
                ItemStack banner = source.copy();
                banner.setCount(1);
                banners.set(slot, banner);
                synchronize();
                return slot;
            }
        }
        return -1;
    }

    public ItemStack removeLast() {
        for (int slot = banners.size() - 1; slot >= 0; slot--) {
            ItemStack banner = banners.get(slot);
            if (!banner.isEmpty()) {
                banners.set(slot, ItemStack.EMPTY);
                synchronize();
                return banner;
            }
        }
        return ItemStack.EMPTY;
    }

    public void load(CompoundTag tag) {
        readSlots(tag);
        lastSync = null;
        synchronize();
    }

    private void readSlots(CompoundTag tag) {
        for (int slot = 0; slot < banners.size(); slot++) {
            banners.set(slot, ItemStack.EMPTY);
        }

        ListTag savedBanners = tag.getList(bannersTag, Tag.TAG_COMPOUND);
        for (int index = 0; index < savedBanners.size(); index++) {
            CompoundTag bannerTag = savedBanners.getCompound(index);
            int slot = bannerTag.getInt(TAG_SLOT);
            ItemStack banner = MinecraftVersionCompat.readItem(
                    bannerTag.getCompound(TAG_ITEM), host.registryAccess());
            if (slot >= 0 && slot < banners.size() && banner.getItem() instanceof BannerItem) {
                banner.setCount(1);
                banners.set(slot, banner);
            }
        }
    }

    public void save(CompoundTag tag) {
        tag.put(bannersTag, serialize());
    }

    public void dropAll() {
        for (int slot = 0; slot < banners.size(); slot++) {
            ItemStack banner = banners.get(slot);
            if (!banner.isEmpty()) {
                host.drop(banner);
                banners.set(slot, ItemStack.EMPTY);
            }
        }
        synchronize();
    }

    private void synchronize() {
        if (host.clientSide()) {
            return;
        }
        CompoundTag data = new CompoundTag();
        data.put(bannersTag, serialize());
        host.setSynchronizedData(data);
    }

    private ListTag serialize() {
        ListTag savedBanners = new ListTag();
        for (int slot = 0; slot < banners.size(); slot++) {
            ItemStack banner = banners.get(slot);
            if (banner.isEmpty()) {
                continue;
            }
            CompoundTag bannerTag = new CompoundTag();
            bannerTag.putInt(TAG_SLOT, slot);
            bannerTag.put(TAG_ITEM, MinecraftVersionCompat.writeItem(
                    banner, host.registryAccess()));
            savedBanners.add(bannerTag);
        }
        return savedBanners;
    }

    private record EntityBanners(Entity entity, EntityDataAccessor<CompoundTag> key) implements Host {
        @Override public boolean clientSide() { return entity.level().isClientSide; }
        @Override public RegistryAccess registryAccess() { return entity.level().registryAccess(); }
        @Override public CompoundTag synchronizedData() { return entity.getEntityData().get(key); }
        @Override public void setSynchronizedData(CompoundTag data) { entity.getEntityData().set(key, data); }
        @Override public void drop(ItemStack stack) { entity.spawnAtLocation(stack); }
    }

    public interface Host {
        boolean clientSide();

        RegistryAccess registryAccess();

        CompoundTag synchronizedData();

        void setSynchronizedData(CompoundTag data);

        void drop(ItemStack stack);
    }
}
