package me.mss1r.siegeworks.item;

import java.util.List;
import me.mss1r.siegeworks.platform.MinecraftVersionCompat;
import me.mss1r.siegeworks.registry.SiegeworksItems;
import me.mss1r.siegeworks.registry.SiegeworksSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.level.Level;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

public class PowderFlaskItem extends Item {
    private static final int CAPACITY = 64;
    private static final int PER_ITEM = 8;
    private static final int PER_USE = 4;
    private static final String STOCK = "PowderMeasures";

    private static final String OPEN = "FlaskOpen";

    public static boolean isOpen(ItemStack stack) {
        return MinecraftVersionCompat.customData(stack).getBoolean(OPEN);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack flask = player.getItemInHand(hand);
        if (!level.isClientSide) {
            boolean opening = !isOpen(flask);
            MinecraftVersionCompat.editCustomData(flask, tag -> {
                if (opening) tag.putBoolean(OPEN, true);
                else tag.remove(OPEN);
            });
            level.playSound(null, player.blockPosition(), (opening ? SiegeworksSounds.FLASK_OPEN : SiegeworksSounds.FLASK_CLOSE).get(),
                    SoundSource.PLAYERS, .5F, .9F);
            player.getCooldowns().addCooldown(this, 15);
        }
        return InteractionResultHolder.sidedSuccess(flask, level.isClientSide);
    }

    public PowderFlaskItem(Properties properties) {
        super(properties.stacksTo(1));
    }

    // Existing flasks store quarter-charges in PowderMeasures.
    public static int charges(ItemStack stack) {
        return measures(stack) / PER_USE;
    }

    public static int measures(ItemStack stack) {
        return Math.max(0, Math.min(CAPACITY, MinecraftVersionCompat.customData(stack).getInt(STOCK)));
    }

    private static void setMeasures(ItemStack stack, int amount) {
        MinecraftVersionCompat.editCustomData(stack, tag -> {
            if (amount == 0) tag.remove(STOCK);
            else tag.putInt(STOCK, amount);
        });
    }

    public static boolean available(ItemStack stack) {
        return stack.getItem() instanceof PowderFlaskItem && measures(stack) >= PER_USE;
    }

    public static void refill(ItemStack flask, ItemStack powder) {
        if (!(flask.getItem() instanceof PowderFlaskItem) || !powder.is(SiegeworksItems.BLACK_POWDER.get())) return;
        int stock = measures(flask);
        int count = Math.min(powder.getCount(), (CAPACITY - stock) / PER_ITEM);
        if (count == 0) return;
        powder.shrink(count);
        setMeasures(flask, stock + count * PER_ITEM);
    }

    public static boolean spend(ItemStack flask, boolean creative) {
        if (!available(flask)) return false;
        if (!creative) setMeasures(flask, measures(flask) - PER_USE);
        return true;
    }

    @Override
    public boolean overrideStackedOnOther(ItemStack flask, Slot slot, ClickAction action, Player player) {
        if (action != ClickAction.SECONDARY || !slot.getItem().is(SiegeworksItems.BLACK_POWDER.get())
                || !slot.allowModification(player)) return false;
        int stock = measures(flask);
        if (!isOpen(flask)) return true;
        int room = (CAPACITY - stock) / PER_ITEM;
        if (room > 0) {
            ItemStack taken = slot.safeTake(room, room, player);
            setMeasures(flask, stock + taken.getCount() * PER_ITEM);
        }
        return true;
    }

    @Override
    public boolean overrideOtherStackedOnMe(ItemStack flask, ItemStack cursor, Slot slot, ClickAction action,
                                             Player player, SlotAccess access) {
        if (action != ClickAction.SECONDARY || !slot.allowModification(player)) return false;
        int stock = measures(flask);
        if (cursor.isEmpty()) {
            int whole = stock / PER_ITEM;
            if (whole == 0) return false;
            if (access.set(new ItemStack(SiegeworksItems.BLACK_POWDER.get(), whole))) {
                setMeasures(flask, stock % PER_ITEM);
            }
        } else if (cursor.is(SiegeworksItems.BLACK_POWDER.get())) {
            if (isOpen(flask)) refill(flask, cursor);
        } else return false;
        // A crafting grid recalculates the dyed flask on setItem, not on setChanged.
        if (measures(flask) != stock) slot.set(flask);
        return true;
    }

    @Override public boolean isBarVisible(ItemStack stack) { return measures(stack) > 0; }
    @Override public int getBarWidth(ItemStack stack) { return Math.round(13F * measures(stack) / CAPACITY); }
    @Override public int getBarColor(ItemStack stack) { return 0xD9AA56; }

    @Override
    //? if <1.21 {
    /*public void appendHoverText(ItemStack stack, net.minecraft.world.level.Level level, List<Component> tooltip, TooltipFlag flag) {
    *///?} else {
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
    //?}
        tooltip.add(Component.translatable("item.siegeworks.powder_flask.stock", charges(stack), CAPACITY / PER_USE)
                .withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.translatable("item.siegeworks.powder_flask.hint").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable(isOpen(stack) ? "item.siegeworks.powder_flask.open" : "item.siegeworks.powder_flask.closed").withStyle(ChatFormatting.GRAY));
    }
}
