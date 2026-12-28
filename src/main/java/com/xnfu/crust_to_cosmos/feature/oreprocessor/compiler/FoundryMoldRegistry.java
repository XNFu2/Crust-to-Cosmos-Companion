package com.xnfu.crust_to_cosmos.feature.oreprocessor.compiler;

import com.igteam.immersivegeology.common.block.multiblocks.recipe.FoundryRecipe;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.crafting.SizedFluidIngredient;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Maps molten metal fluids and IG graphite molds to cast item outputs.
 * Built once during route compilation from {@link FoundryRecipe}.
 */
public final class FoundryMoldRegistry {
    public static final ResourceLocation DEFAULT_INGOT_MOLD_ID =
            ResourceLocation.fromNamespaceAndPath("immersivegeology", "mold_ingot_graphite");

    private final Map<Fluid, Map<Item, CastEntry>> byFluid = new HashMap<>();
    private final Set<Item> supportedMolds = new HashSet<>();
    private final Item defaultIngotMold;

    public record CastEntry(ItemStack output, int fluidAmountMb, int energy, int time) {
    }

    public record CastResolution(ItemStack output, double expectedCount, boolean usedFallback) {
    }

    public FoundryMoldRegistry() {
        this.defaultIngotMold = BuiltInRegistries.ITEM.getOptional(DEFAULT_INGOT_MOLD_ID).orElse(Items.AIR);
    }

    public static FoundryMoldRegistry build(RecipeManager recipeManager) {
        FoundryMoldRegistry registry = new FoundryMoldRegistry();
        if (registry.defaultIngotMold != Items.AIR) {
            registry.supportedMolds.add(registry.defaultIngotMold);
        }

        for (RecipeHolder<?> holder : recipeManager.getRecipes()) {
            if (!(holder.value() instanceof FoundryRecipe fr)) {
                continue;
            }
            if (fr.mold == null || fr.mold == Items.AIR) {
                continue;
            }
            ItemStack out = fr.itemOutput.get();
            if (out.isEmpty()) {
                continue;
            }
            SizedFluidIngredient fluidIn = fr.fluidIn;
            if (fluidIn == null || fluidIn.amount() <= 0) {
                continue;
            }
            registry.supportedMolds.add(fr.mold);
            CastEntry entry = new CastEntry(
                    out.copy(),
                    fluidIn.amount(),
                    Math.max(0, fr.getTotalProcessEnergy()),
                    Math.max(1, fr.getTotalProcessTime())
            );
            for (FluidStack fs : fluidIn.getFluids()) {
                Fluid fluid = fs.getFluid();
                if (fluid == Fluids.EMPTY) {
                    continue;
                }
                registry.byFluid
                        .computeIfAbsent(fluid, k -> new HashMap<>())
                        .putIfAbsent(fr.mold, entry);
            }
        }
        return registry;
    }

    public boolean isSupportedMold(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        return supportedMolds.contains(stack.getItem());
    }

    public boolean canCast(Fluid moltenFluid) {
        Map<Item, CastEntry> map = byFluid.get(moltenFluid);
        return map != null && !map.isEmpty();
    }

    public Item getDefaultIngotMold() {
        return defaultIngotMold;
    }

    public CastEntry getDefaultIngotEntry(Fluid moltenFluid) {
        Map<Item, CastEntry> map = byFluid.get(moltenFluid);
        if (map == null || map.isEmpty()) {
            return null;
        }
        CastEntry entry = defaultIngotMold != Items.AIR ? map.get(defaultIngotMold) : null;
        if (entry != null) {
            return entry;
        }
        return map.values().iterator().next();
    }

    /**
     * Resolves a molten metal amount into the cast output for the requested mold.
     * Empty mold slots default to graphite ingot mold; unsupported fluid/mold pairs
     * cleanly fall back to ingot casting and set {@code usedFallback = true}.
     */
    public CastResolution resolveCast(Fluid moltenFluid, double moltenMb, ItemStack moldStack) {
        Map<Item, CastEntry> map = byFluid.get(moltenFluid);
        if (map == null || map.isEmpty() || moltenMb <= 0.0) {
            return null;
        }

        boolean usedFallback = false;
        CastEntry entry;
        if (moldStack == null || moldStack.isEmpty()) {
            entry = getDefaultIngotEntry(moltenFluid);
        } else {
            entry = map.get(moldStack.getItem());
            if (entry == null) {
                entry = getDefaultIngotEntry(moltenFluid);
                usedFallback = true;
            }
        }
        if (entry == null || entry.fluidAmountMb() <= 0) {
            return null;
        }

        double expected = (moltenMb / entry.fluidAmountMb()) * Math.max(1, entry.output().getCount());
        ItemStack single = entry.output().copy();
        single.setCount(1);
        return new CastResolution(single, expected, usedFallback);
    }

    public Set<Item> getSupportedMolds() {
        return Collections.unmodifiableSet(supportedMolds);
    }

    public int getFluidCount() {
        return byFluid.size();
    }
}
