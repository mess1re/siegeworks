package me.mss1r.siegeworks.gameplay.maintenance;

import me.mss1r.axiomata.blueprint.api.definition.BlueprintDefinition;
import me.mss1r.axiomata.blueprint.api.definition.BlueprintDefinition.Material;
import me.mss1r.axiomata.blueprint.api.definition.BlueprintDefinitions;
import me.mss1r.siegeworks.entity.siege.SiegeLadderEntity;
import me.mss1r.siegeworks.entity.siege.SiegeTowerEntity;
import me.mss1r.siegeworks.entity.base.AbstractSiegeEntity;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Repair and dismantle costs, derived from the blueprint as loaded by Axiomata. A tag material is paid with any item of
 * the tag and refunded as the item the blueprint names for it in {@code returns}.
 */
public final class SiegeMaintenanceData {
    private static final int HITS_PER_RESOURCE = 4;
    // A ladder is crafted, not built: its base, then each section in the same pattern with the ladder for a stick.
    private static final ResourceLocation LOGS = ResourceLocation.tryParse("minecraft:logs");
    private static final ResourceLocation OAK_LOG = ResourceLocation.tryParse("minecraft:oak_log");
    private static final ResourceLocation STICK = ResourceLocation.tryParse("minecraft:stick");

    private SiegeMaintenanceData() {
    }

    public static MaintenanceRecipe forSiege(AbstractSiegeEntity siege) {
        // Axiomata handles partly built machines and tracks which materials were actually paid.
        if (!siege.isFullyBuilt()) return MaintenanceRecipe.empty();
        if (siege instanceof SiegeLadderEntity ladder) {
            List<Material> crafted = List.of(
                    Material.ofTag(LOGS, 6 + 6 * ladder.getSections()).withReturns(OAK_LOG),
                    Material.ofItem(STICK, 3 + 2 * ladder.getSections()));
            return new MaintenanceRecipe(crafted, total(crafted) * HITS_PER_RESOURCE);
        }
        BlueprintDefinition recipe = findRecipe(siege);
        if (recipe == null) {
            return MaintenanceRecipe.empty();
        }

        Map<String, Material> ingredients = new LinkedHashMap<>();
        int authoredHits = 0;
        for (var stage : recipe.stages()) {
            stage.materials().forEach(material -> add(ingredients, material));
            authoredHits += Math.max(0, stage.hits());
        }
        int totalHits = authoredHits > 0
                ? authoredHits
                : Math.max(1, total(List.copyOf(ingredients.values())) * HITS_PER_RESOURCE);
        if (siege instanceof SiegeTowerEntity tower) {
            tower.getLeatherMaterials().forEach((item, count) -> add(ingredients, Material.ofItem(item, count)));
        }
        return new MaintenanceRecipe(List.copyOf(ingredients.values()), totalHits);
    }

    public static List<Material> repairCost(AbstractSiegeEntity siege) {
        MaintenanceRecipe recipe = forSiege(siege);
        if (recipe.isEmpty()) {
            return List.of();
        }

        float missingRatio = 1.0F - Math.max(0.0F, Math.min(1.0F, siege.getHealth() / siege.getMaxHealth()));
        if (missingRatio <= 0.001F) {
            return List.of();
        }

        List<Material> result = new ArrayList<>();
        for (Material material : recipe.ingredients()) {
            result.add(material.withCount(Math.max(1, (int) Math.ceil(material.count() * missingRatio))));
        }
        return result;
    }

    public static List<Material> dismantleRefund(AbstractSiegeEntity siege) {
        MaintenanceRecipe recipe = forSiege(siege);
        if (recipe.isEmpty()) {
            return List.of();
        }

        float healthRatio = Math.max(0.0F, Math.min(1.0F, siege.getHealth() / siege.getMaxHealth()));
        List<Material> result = new ArrayList<>();
        for (Material material : recipe.ingredients()) {
            int refund = (int) Math.floor(material.count() * healthRatio * 0.5F);
            if (refund > 0) {
                result.add(Material.ofItem(BuiltInRegistries.ITEM.getKey(material.returnStack().getItem()), refund));
            }
        }
        return result;
    }

    public static List<Component> formatItems(List<Material> materials) {
        return materials.stream()
                .<Component>map(material -> Component.literal(material.count() + " × ").append(material.displayName()))
                .toList();
    }

    /** Count of a material, by its key ({@code minecraft:oak_log} or {@code #minecraft:logs}), in a list. */
    public static int count(List<Material> materials, String key) {
        return materials.stream().filter(material -> material.key().equals(key)).mapToInt(Material::count).sum();
    }

    public static int countResources(AbstractSiegeEntity siege) {
        return total(forSiege(siege).ingredients());
    }

    private static int total(List<Material> materials) {
        return materials.stream().mapToInt(Material::count).sum();
    }

    public static int dismantleRequiredHits(AbstractSiegeEntity siege) {
        MaintenanceRecipe recipe = forSiege(siege);
        return recipe.isEmpty() ? 0 : Math.max(1, (int) Math.ceil(recipe.requiredHits() * 0.5D));
    }

    @Nullable
    private static BlueprintDefinition findRecipe(AbstractSiegeEntity siege) {
        ResourceLocation type = BuiltInRegistries.ENTITY_TYPE.getKey(siege.getType());
        BlueprintDefinition original = BlueprintDefinitions.get(siege.buildProgress().blueprintId());
        if (original != null && type.equals(original.result().entity())) return original;

        // Creative placement and older saves may have no blueprint id.
        return BlueprintDefinitions.allById().entrySet().stream()
                .filter(entry -> type.equals(entry.getValue().result().entity()))
                .min(Map.Entry.comparingByKey())
                .map(Map.Entry::getValue)
                .orElse(null);
    }

    private static void add(Map<String, Material> materials, Material material) {
        materials.merge(material.key(), material, (existing, more) -> existing.withCount(existing.count() + more.count()));
    }

    public record MaintenanceRecipe(List<Material> ingredients, int requiredHits) {
        private static MaintenanceRecipe empty() {
            return new MaintenanceRecipe(List.of(), 0);
        }

        public boolean isEmpty() {
            return ingredients.isEmpty();
        }
    }
}
