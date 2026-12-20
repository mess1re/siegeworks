package me.mss1r.siegeworks.item.crafting;

import java.util.function.IntFunction;
import me.mss1r.siegeworks.item.PowderFlaskItem;
import me.mss1r.siegeworks.registry.SiegeworksItems;
import me.mss1r.siegeworks.registry.SiegeworksRecipes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;
//? if <1.21 {
/*import net.minecraft.core.RegistryAccess;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.CraftingContainer;
*///?} else {
import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.crafting.CraftingInput;
//?}

public final class PowderFlaskDyeRecipe extends CustomRecipe {
    //? if <1.21 {
    /*public PowderFlaskDyeRecipe(ResourceLocation id, CraftingBookCategory category) {
        super(id, category);
    }

    @Override public boolean matches(CraftingContainer grid, Level level) {
        return find(grid.getContainerSize(), grid::getItem) != null;
    }

    @Override public ItemStack assemble(CraftingContainer grid, RegistryAccess access) {
        return dye(find(grid.getContainerSize(), grid::getItem));
    }
    *///?} else {
    public PowderFlaskDyeRecipe(CraftingBookCategory category) {
        super(category);
    }

    @Override public boolean matches(CraftingInput grid, Level level) {
        return grid.ingredientCount() == 2 && find(grid.size(), grid::getItem) != null;
    }

    @Override public ItemStack assemble(CraftingInput grid, HolderLookup.Provider access) {
        return dye(find(grid.size(), grid::getItem));
    }
    //?}

    private record Match(ItemStack flask, Item result) {}

    private static Match find(int size, IntFunction<ItemStack> slot) {
        ItemStack flask = ItemStack.EMPTY;
        Item result = null;
        for (int i = 0; i < size; i++) {
            ItemStack stack = slot.apply(i);
            if (stack.isEmpty()) continue;
            if (flask.isEmpty() && stack.getItem() instanceof PowderFlaskItem) flask = stack;
            else if (result == null && stack.is(Items.WHITE_DYE)) result = SiegeworksItems.POWDER_FLASK.get();
            else if (result == null && stack.is(Items.BLACK_DYE)) result = SiegeworksItems.POWDER_FLASK_DUSK.get();
            else return null;
        }
        return flask.isEmpty() || result == null || flask.is(result) ? null : new Match(flask, result);
    }

    private static ItemStack dye(Match match) {
        if (match == null) return ItemStack.EMPTY;
        // Even half a charge has to survive a colour change.
        //? if <1.21 {
        /*ItemStack dyed = new ItemStack(match.result);
        if (match.flask.hasTag()) dyed.setTag(match.flask.getTag().copy());
        return dyed;
        *///?} else {
        return match.flask.transmuteCopy(match.result, 1);
        //?}
    }

    @Override public boolean canCraftInDimensions(int width, int height) {
        return width * height >= 2;
    }

    @Override public RecipeSerializer<?> getSerializer() {
        return SiegeworksRecipes.POWDER_FLASK_DYE.get();
    }
}
