package com.xnfu.crust_to_cosmos.feature.oreprocessor.compiler;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;

import java.io.Reader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Loads datapack blacklists and manual override routes from:
 * - {@code data/<namespace>/ctc_ore_processor/blacklist.json}
 * - {@code data/<namespace>/ctc_ore_processor/overrides/*.json}
 */
public final class OreProcessorOverrideLoader {
    public record OverrideData(
            Set<ResourceLocation> disabledInputs,
            Set<ResourceLocation> disabledRecipes,
            Set<ResourceLocation> disabledRouteIds,
            Set<String> replacedMinerals,
            List<CompiledOreRoute> overrideRoutes
    ) {
        public static OverrideData empty() {
            return new OverrideData(Set.of(), Set.of(), Set.of(), Set.of(), List.of());
        }
    }

    private OreProcessorOverrideLoader() {
    }

    public static OverrideData load(ResourceManager resourceManager) {
        Set<ResourceLocation> disabledInputs = new HashSet<>();
        Set<ResourceLocation> disabledRecipes = new HashSet<>();
        Set<ResourceLocation> disabledRouteIds = new HashSet<>();
        Set<String> replacedMinerals = new HashSet<>();
        List<CompiledOreRoute> overrideRoutes = new ArrayList<>();

        // 1. Load all blacklist.json files across namespaces
        Map<ResourceLocation, Resource> blacklists = resourceManager.listResources(
                "ctc_ore_processor",
                id -> id.getPath().equals("ctc_ore_processor/blacklist.json")
        );
        for (Map.Entry<ResourceLocation, Resource> entry : blacklists.entrySet()) {
            try (Reader reader = entry.getValue().openAsReader()) {
                JsonObject obj = JsonParser.parseReader(reader).getAsJsonObject();
                readIdArray(obj, "disabled_inputs", disabledInputs);
                readIdArray(obj, "disabled_recipes", disabledRecipes);
                readIdArray(obj, "disabled_route_ids", disabledRouteIds);
            } catch (Exception e) {
                CrustToCosmosCompanion.LOGGER.warn("[OreProcessor] Failed to parse blacklist {}: {}",
                        entry.getKey(), e.getMessage());
            }
        }

        // 2. Load all overrides/*.json files across namespaces
        Map<ResourceLocation, Resource> overrides = resourceManager.listResources(
                "ctc_ore_processor/overrides",
                id -> id.getPath().endsWith(".json")
        );
        for (Map.Entry<ResourceLocation, Resource> entry : overrides.entrySet()) {
            try (Reader reader = entry.getValue().openAsReader()) {
                JsonObject obj = JsonParser.parseReader(reader).getAsJsonObject();
                CompiledOreRoute route = parseOverrideRoute(entry.getKey(), obj, replacedMinerals);
                if (route != null) {
                    overrideRoutes.add(route);
                }
            } catch (Exception e) {
                CrustToCosmosCompanion.LOGGER.warn("[OreProcessor] Failed to parse override {}: {}",
                        entry.getKey(), e.getMessage());
            }
        }

        return new OverrideData(disabledInputs, disabledRecipes, disabledRouteIds, replacedMinerals, overrideRoutes);
    }

    private static void readIdArray(JsonObject obj, String key, Set<ResourceLocation> out) {
        if (!obj.has(key) || !obj.get(key).isJsonArray()) {
            return;
        }
        for (JsonElement el : obj.getAsJsonArray(key)) {
            if (el.isJsonPrimitive()) {
                ResourceLocation rl = ResourceLocation.tryParse(el.getAsString());
                if (rl != null) {
                    out.add(rl);
                }
            }
        }
    }

    private static CompiledOreRoute parseOverrideRoute(
            ResourceLocation fileId,
            JsonObject obj,
            Set<String> replacedMinerals
    ) {
        String idStr = obj.has("id") ? obj.get("id").getAsString() : fileId.toString().replace(".json", "");
        ResourceLocation routeId = ResourceLocation.tryParse(idStr);
        if (routeId == null) {
            return null;
        }

        String mineralId = obj.has("replace_mineral") ? obj.get("replace_mineral").getAsString() : "";
        if (!mineralId.isBlank()) {
            replacedMinerals.add(mineralId);
        } else if (obj.has("mineral")) {
            mineralId = obj.get("mineral").getAsString();
        } else {
            mineralId = routeId.getPath();
        }

        ItemStack repInput = ItemStack.EMPTY;
        if (obj.has("inputs") && obj.get("inputs").isJsonArray()) {
            JsonArray arr = obj.getAsJsonArray("inputs");
            if (!arr.isEmpty() && arr.get(0).isJsonObject()) {
                Ingredient ing = parseIngredient(arr.get(0).getAsJsonObject());
                ItemStack[] items = ing.getItems();
                if (items.length > 0) {
                    repInput = items[0].copy();
                    repInput.setCount(arr.get(0).getAsJsonObject().has("count")
                            ? Math.max(1, arr.get(0).getAsJsonObject().get("count").getAsInt()) : 1);
                }
            }
        }

        List<CompiledOreRoute.AdditiveCost> additives = new ArrayList<>();
        if (obj.has("additives") && obj.get("additives").isJsonArray()) {
            for (JsonElement el : obj.getAsJsonArray("additives")) {
                if (!el.isJsonObject()) {
                    continue;
                }
                JsonObject ao = el.getAsJsonObject();
                Ingredient ing = parseIngredient(ao);
                double amt = ao.has("chance") ? ao.get("chance").getAsDouble()
                        : (ao.has("count") ? ao.get("count").getAsDouble() : 1.0);
                if (!ing.isEmpty() && amt > 0.0) {
                    additives.add(CompiledOreRoute.AdditiveCost.ofIngredient(ing, amt));
                }
            }
        }

        List<FluidStack> fluidInputs = parseFluidList(obj, "fluids");
        List<CompiledOreRoute.ChancedItem> outputs = parseChancedItemList(obj, "outputs");
        List<CompiledOreRoute.ChancedItem> byproducts = parseChancedItemList(obj, "byproducts");
        List<FluidStack> fluidOutputs = parseFluidList(obj, "fluid_outputs");
        long energy = obj.has("energy") ? Math.max(0L, obj.get("energy").getAsLong()) : 100_000L;
        int time = obj.has("time") ? Math.max(1, obj.get("time").getAsInt()) : 40;

        if (repInput.isEmpty() || (outputs.isEmpty() && byproducts.isEmpty() && fluidOutputs.isEmpty())) {
            return null;
        }

        return new CompiledOreRoute(
                routeId,
                mineralId,
                CompiledOreRoute.RouteCategory.OVERRIDE,
                repInput,
                List.copyOf(additives),
                List.copyOf(fluidInputs),
                List.copyOf(outputs),
                List.copyOf(byproducts),
                List.of(),
                List.copyOf(fluidOutputs),
                energy,
                time,
                List.of("override:" + fileId),
                10_000
        );
    }

    private static Ingredient parseIngredient(JsonObject obj) {
        if (obj.has("item")) {
            ResourceLocation id = ResourceLocation.tryParse(obj.get("item").getAsString());
            if (id != null) {
                Item item = BuiltInRegistries.ITEM.getOptional(id).orElse(Items.AIR);
                if (item != Items.AIR) {
                    return Ingredient.of(item);
                }
            }
        }
        if (obj.has("tag")) {
            ResourceLocation id = ResourceLocation.tryParse(obj.get("tag").getAsString());
            if (id != null) {
                return Ingredient.of(ItemTags.create(id));
            }
        }
        return Ingredient.EMPTY;
    }

    private static List<FluidStack> parseFluidList(JsonObject obj, String key) {
        List<FluidStack> result = new ArrayList<>();
        if (!obj.has(key) || !obj.get(key).isJsonArray()) {
            return result;
        }
        for (JsonElement el : obj.getAsJsonArray(key)) {
            if (!el.isJsonObject()) {
                continue;
            }
            JsonObject fo = el.getAsJsonObject();
            String idStr = fo.has("fluid") ? fo.get("fluid").getAsString()
                    : (fo.has("id") ? fo.get("id").getAsString() : "");
            int amount = fo.has("amount") ? fo.get("amount").getAsInt() : 0;
            ResourceLocation rl = ResourceLocation.tryParse(idStr);
            if (rl != null && amount > 0) {
                Fluid fluid = BuiltInRegistries.FLUID.getOptional(rl).orElse(Fluids.EMPTY);
                if (fluid != Fluids.EMPTY) {
                    result.add(new FluidStack(fluid, amount));
                }
            }
        }
        return result;
    }

    private static List<CompiledOreRoute.ChancedItem> parseChancedItemList(JsonObject obj, String key) {
        List<CompiledOreRoute.ChancedItem> result = new ArrayList<>();
        if (!obj.has(key) || !obj.get(key).isJsonArray()) {
            return result;
        }
        for (JsonElement el : obj.getAsJsonArray(key)) {
            if (!el.isJsonObject()) {
                continue;
            }
            JsonObject io = el.getAsJsonObject();
            String idStr = io.has("item") ? io.get("item").getAsString()
                    : (io.has("id") ? io.get("id").getAsString() : "");
            ResourceLocation rl = ResourceLocation.tryParse(idStr);
            if (rl == null) {
                continue;
            }
            Item item = BuiltInRegistries.ITEM.getOptional(rl).orElse(Items.AIR);
            if (item == Items.AIR) {
                continue;
            }
            double count = io.has("count") ? io.get("count").getAsDouble() : 1.0;
            double chance = io.has("chance") ? io.get("chance").getAsDouble() : 1.0;
            double expected = count * chance;
            if (expected > 0.0) {
                result.add(new CompiledOreRoute.ChancedItem(new ItemStack(item), expected));
            }
        }
        return result;
    }
}
