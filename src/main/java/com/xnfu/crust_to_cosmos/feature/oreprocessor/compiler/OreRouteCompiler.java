package com.xnfu.crust_to_cosmos.feature.oreprocessor.compiler;

import blusunrize.immersiveengineering.api.crafting.ArcFurnaceRecipe;
import blusunrize.immersiveengineering.api.crafting.CrusherRecipe;
import blusunrize.immersiveengineering.api.crafting.IngredientWithSize;
import blusunrize.immersiveengineering.api.crafting.StackWithChance;
import com.igteam.immersivegeology.common.block.multiblocks.recipe.BallmillRecipe;
import com.igteam.immersivegeology.common.block.multiblocks.recipe.BulkBlastFluxRecipe;
import com.igteam.immersivegeology.common.block.multiblocks.recipe.BulkBlastFurnaceRecipe;
import com.igteam.immersivegeology.common.block.multiblocks.recipe.CentrifugeRecipe;
import com.igteam.immersivegeology.common.block.multiblocks.recipe.ChemicalRecipe;
import com.igteam.immersivegeology.common.block.multiblocks.recipe.CrystallizerRecipe;
import com.igteam.immersivegeology.common.block.multiblocks.recipe.GravitySeparatorRecipe;
import com.igteam.immersivegeology.common.block.multiblocks.recipe.PelletizerRecipe;
import com.igteam.immersivegeology.common.block.multiblocks.recipe.RevFurnaceRecipe;
import com.igteam.immersivegeology.common.block.multiblocks.recipe.RotaryKilnRecipe;
import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import com.xnfu.crust_to_cosmos.core.config.CtcServerConfig;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.crafting.SizedFluidIngredient;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Compiles native IG & IE ore-processing recipes into folded O(1) {@link CompiledOreRoute}s
 * using Inventory-Bag DAG expansion so solid+slurry dual branches are preserved together.
 */
public final class OreRouteCompiler {
    private static final int MAX_DEPTH = 12;
    private static final int MAX_RAW_ROUTES_PER_MINERAL = 24;
    private static final int MAX_FINAL_ROUTES_PER_MINERAL = 6;
    private static final int MAX_EXPANSIONS_PER_MINERAL = 350;

    private static final Set<String> COAL_MINERALS = Set.of("anthracite", "bituminous", "lignite");
    private static final ResourceLocation SO2_ID = ResourceLocation.fromNamespaceAndPath("immersivegeology", "fluid_sulfur_dioxide");
    private static final ResourceLocation WASTE_ID = ResourceLocation.fromNamespaceAndPath("immersivegeology", "fluid_chemical_waste");
    private static final ResourceLocation CALCIUM_OXIDE_ID = ResourceLocation.fromNamespaceAndPath("immersivegeology", "metal_oxide_calcium");
    private static final ResourceLocation WATER_ID = ResourceLocation.withDefaultNamespace("water");

    private OreRouteCompiler() {
    }

    public record CompilationResult(
            List<CompiledOreRoute> routes,
            Map<Item, List<CompiledOreRoute>> routesByInput,
            Map<Item, Double> gradeMultipliers,
            Map<Item, String> itemToMineral,
            Set<Item> knownAdditives,
            FoundryMoldRegistry moldRegistry,
            CompilationStats stats
    ) {
    }

    public record CompilationStats(
            int totalRoutes,
            int mineralCount,
            int scannedRecipes,
            int skippedRecipes,
            int blacklistHits,
            int overrideRoutes,
            int moltenMetalCount,
            long compileTimeMs
    ) {
    }

    private enum StepKind {
        CRUSHER, GRAVITY, BALLMILL, REV_FURNACE, ROTARY_KILN,
        CHEMICAL, CENTRIFUGE, CRYSTALLIZER, PELLETIZER, BULK_BLAST, ARC_FURNACE
    }

    private record ItemOut(Item item, double count, boolean byproduct) {
    }

    private record FluidOut(Fluid fluid, double amountMb, boolean recoveredAcid) {
    }

    private record FluidIn(Fluid fluid, double amountMb) {
    }

    private record StepAdditive(Ingredient ingredient, double count, Item primaryDisplay) {
    }

    private static final class ProcStep {
        final StepKind kind;
        final ResourceLocation recipeId;
        final Item primaryItemIn;
        final double itemInCount;
        final Fluid primaryFluidIn;
        final double fluidInAmount;
        final List<FluidIn> extraFluidsIn;
        final List<StepAdditive> additives;
        final List<ItemOut> itemOuts;
        final List<FluidOut> fluidOuts;
        final long energyFe;
        final int timeTicks;
        final boolean isPyro;
        final boolean isHydro;

        ProcStep(
                StepKind kind,
                ResourceLocation recipeId,
                Item primaryItemIn,
                double itemInCount,
                Fluid primaryFluidIn,
                double fluidInAmount,
                List<FluidIn> extraFluidsIn,
                List<StepAdditive> additives,
                List<ItemOut> itemOuts,
                List<FluidOut> fluidOuts,
                long energyFe,
                int timeTicks,
                boolean isPyro,
                boolean isHydro
        ) {
            this.kind = kind;
            this.recipeId = recipeId;
            this.primaryItemIn = primaryItemIn;
            this.itemInCount = itemInCount;
            this.primaryFluidIn = primaryFluidIn;
            this.fluidInAmount = fluidInAmount;
            this.extraFluidsIn = extraFluidsIn;
            this.additives = additives;
            this.itemOuts = itemOuts;
            this.fluidOuts = fluidOuts;
            this.energyFe = energyFe;
            this.timeTicks = timeTicks;
            this.isPyro = isPyro;
            this.isHydro = isHydro;
        }

        String shortLabel() {
            return kind.name().toLowerCase(Locale.ROOT) + ":" + recipeId.getPath();
        }
    }

    private static final class BagState {
        final Map<Item, Double> items = new LinkedHashMap<>();
        final Map<Fluid, Double> fluids = new LinkedHashMap<>();
        final Map<Fluid, Double> moltenOutputs = new LinkedHashMap<>();
        final Map<Item, Double> byproducts = new LinkedHashMap<>();
        final Map<Fluid, Double> netFluidIn = new LinkedHashMap<>();
        final Map<Fluid, Double> netFluidRecovered = new LinkedHashMap<>();
        final Map<Item, AdditiveAccum> additives = new LinkedHashMap<>();
        final List<String> trace = new ArrayList<>();
        final Set<String> usedStepKeys = new HashSet<>();
        double totalEnergy = 0.0;
        double totalTime = 0.0;
        boolean sawPyro = false;
        boolean sawHydro = false;

        BagState copy() {
            BagState c = new BagState();
            c.items.putAll(this.items);
            c.fluids.putAll(this.fluids);
            c.moltenOutputs.putAll(this.moltenOutputs);
            c.byproducts.putAll(this.byproducts);
            c.netFluidIn.putAll(this.netFluidIn);
            c.netFluidRecovered.putAll(this.netFluidRecovered);
            for (Map.Entry<Item, AdditiveAccum> e : this.additives.entrySet()) {
                c.additives.put(e.getKey(), e.getValue().copy());
            }
            c.trace.addAll(this.trace);
            c.usedStepKeys.addAll(this.usedStepKeys);
            c.totalEnergy = this.totalEnergy;
            c.totalTime = this.totalTime;
            c.sawPyro = this.sawPyro;
            c.sawHydro = this.sawHydro;
            return c;
        }
    }

    private static final class AdditiveAccum {
        final Ingredient ingredient;
        final Item displayItem;
        double amount;

        AdditiveAccum(Ingredient ingredient, Item displayItem, double amount) {
            this.ingredient = ingredient;
            this.displayItem = displayItem;
            this.amount = amount;
        }

        AdditiveAccum copy() {
            return new AdditiveAccum(ingredient, displayItem, amount);
        }
    }

    public static CompilationResult compile(
            RecipeManager recipeManager,
            OreProcessorOverrideLoader.OverrideData overrides
    ) {
        long startNs = System.nanoTime();

        FoundryMoldRegistry moldRegistry = FoundryMoldRegistry.build(recipeManager);
        Fluid so2Fluid = BuiltInRegistries.FLUID.getOptional(SO2_ID).orElse(Fluids.EMPTY);
        Fluid wasteFluid = BuiltInRegistries.FLUID.getOptional(WASTE_ID).orElse(Fluids.EMPTY);
        Fluid waterFluid = BuiltInRegistries.FLUID.getOptional(WATER_ID).orElse(Fluids.EMPTY);
        Item defaultFluxItem = resolveDefaultFluxItem(recipeManager);

        boolean skipCoal = CtcServerConfig.OP_SKIP_COAL_ORES.get();
        boolean freeWater = CtcServerConfig.OP_FREE_WATER_LOOP.get();
        int waterFePer100Mb = CtcServerConfig.OP_WATER_LOOP_FE_PER_100MB.get();
        int cokeToFe = CtcServerConfig.OP_COKE_RATIO_TO_FE.get();
        int blastHeatToFe = CtcServerConfig.OP_BLAST_HEAT_TO_FE.get();
        int kilnHeatToFe = CtcServerConfig.OP_KILN_HEAT_TO_FE.get();
        int revFePerTick = CtcServerConfig.OP_REV_FURNACE_FE_PER_TICK.get();
        int binderFe = CtcServerConfig.OP_PELLETIZER_BINDER_FE.get();
        int electrodeFe = CtcServerConfig.OP_ARC_ELECTRODE_WEAR_FE.get();
        double fluidCostMult = CtcServerConfig.OP_FLUID_COST_MULTIPLIER.get();
        double additiveCostMult = CtcServerConfig.OP_ADDITIVE_COST_MULTIPLIER.get();
        double energyMult = CtcServerConfig.OP_ENERGY_MULTIPLIER.get();
        double timeMult = CtcServerConfig.OP_TIME_MULTIPLIER.get();
        int minTicks = CtcServerConfig.OP_MIN_PROCESS_TICKS.get();

        double yieldPoor = CtcServerConfig.OP_YIELD_MULTIPLIER_POOR.get();
        double yieldNormal = CtcServerConfig.OP_YIELD_MULTIPLIER_NORMAL.get();
        double yieldRich = CtcServerConfig.OP_YIELD_MULTIPLIER_RICH.get();
        double yieldCrushed = CtcServerConfig.OP_YIELD_MULTIPLIER_CRUSHED.get();

        Map<Item, List<ProcStep>> itemSteps = new HashMap<>();
        Map<Fluid, List<ProcStep>> fluidSteps = new HashMap<>();
        int scannedRecipes = 0;
        int skippedRecipes = 0;
        int blacklistHits = 0;

        for (RecipeHolder<?> holder : recipeManager.getRecipes()) {
            ResourceLocation id = holder.id();
            Object recipe = holder.value();

            if (overrides.disabledRecipes().contains(id)) {
                blacklistHits++;
                continue;
            }

            if (recipe instanceof CrusherRecipe cr) {
                scannedRecipes++;
                // Skip ore -> dirty_crushed_ore steps; handled cleanly by grade multipliers!
                if (isCrusherOreToDirty(cr)) {
                    skippedRecipes++;
                    continue;
                }
                ItemStack out = cr.output.get();
                if (out.isEmpty()) {
                    skippedRecipes++;
                    continue;
                }
                List<ItemOut> outs = new ArrayList<>();
                outs.add(new ItemOut(out.getItem(), Math.max(1, out.getCount()), false));
                for (StackWithChance sc : cr.secondaryOutputs) {
                    ItemStack s = sc.stack().get();
                    if (!s.isEmpty() && sc.chance() > 0f) {
                        outs.add(new ItemOut(s.getItem(), s.getCount() * sc.chance(), true));
                    }
                }
                long energy = Math.max(0, cr.getTotalProcessEnergy());
                int time = Math.max(1, cr.getTotalProcessTime());
                for (Item item : uniqueItems(cr.input)) {
                    // Do not turn crushed ore into grit if we only want crushed -> powder/blast/roast (grit still allowed as fallback)
                    addItemStep(itemSteps, new ProcStep(
                            StepKind.CRUSHER, id, item, 1.0, Fluids.EMPTY, 0.0,
                            List.of(), List.of(), outs, List.of(), energy, time, false, false
                    ));
                }
            } else if (recipe instanceof GravitySeparatorRecipe gs) {
                scannedRecipes++;
                ItemStack out = gs.itemOutput.get();
                if (out.isEmpty()) {
                    skippedRecipes++;
                    continue;
                }
                List<ItemOut> outs = new ArrayList<>();
                outs.add(new ItemOut(out.getItem(), Math.max(1, out.getCount()), false));
                ItemStack byp = gs.itemByproduct.get();
                if (!byp.isEmpty() && gs.getChance() > 0f) {
                    outs.add(new ItemOut(byp.getItem(), byp.getCount() * gs.getChance(), true));
                }
                List<FluidIn> extraFluids = new ArrayList<>();
                long waterFe = 0;
                int waterMb = Math.max(0, gs.getTotalProcessWater());
                if (waterMb > 0 && waterFluid != Fluids.EMPTY) {
                    if (freeWater) {
                        waterFe = Math.round((waterMb / 100.0) * waterFePer100Mb);
                    } else {
                        extraFluids.add(new FluidIn(waterFluid, waterMb));
                    }
                }
                int time = Math.max(1, gs.getTotalProcessTime());
                for (Item item : uniqueItems(gs.itemIn)) {
                    addItemStep(itemSteps, new ProcStep(
                            StepKind.GRAVITY, id, item, 1.0, Fluids.EMPTY, 0.0,
                            extraFluids, List.of(), outs, List.of(),
                            Math.max(0, gs.getTotalProcessEnergy()) + waterFe, time, false, true
                    ));
                }
            } else if (recipe instanceof BallmillRecipe bm) {
                scannedRecipes++;
                ItemStack out = bm.itemOutput.get();
                if (out.isEmpty()) {
                    skippedRecipes++;
                    continue;
                }
                List<ItemOut> outs = List.of(new ItemOut(out.getItem(), Math.max(1, out.getCount()), false));
                double inCnt = Math.max(1, bm.itemIn.getCount());
                for (Item item : uniqueItems(bm.itemIn.getBaseIngredient())) {
                    addItemStep(itemSteps, new ProcStep(
                            StepKind.BALLMILL, id, item, inCnt, Fluids.EMPTY, 0.0,
                            List.of(), List.of(), outs, List.of(),
                            Math.max(0, bm.getTotalProcessEnergy()), Math.max(1, bm.getTotalProcessTime()),
                            false, false
                    ));
                }
            } else if (recipe instanceof RevFurnaceRecipe rf) {
                scannedRecipes++;
                ItemStack out = rf.result.get();
                if (out.isEmpty()) {
                    skippedRecipes++;
                    continue;
                }
                List<ItemOut> outs = List.of(new ItemOut(out.getItem(), Math.max(1, out.getCount()), false));
                List<FluidOut> fOuts = new ArrayList<>();
                if (rf.getWasteAmount() > 0 && so2Fluid != Fluids.EMPTY) {
                    fOuts.add(new FluidOut(so2Fluid, rf.getWasteAmount(), false));
                }
                int time = Math.max(1, rf.getTotalProcessTime());
                long energy = (long) time * revFePerTick;
                double inCnt = Math.max(1, rf.input.getCount());
                for (Item item : uniqueItems(rf.input.getBaseIngredient())) {
                    addItemStep(itemSteps, new ProcStep(
                            StepKind.REV_FURNACE, id, item, inCnt, Fluids.EMPTY, 0.0,
                            List.of(), List.of(), outs, fOuts, energy, time, true, false
                    ));
                }
            } else if (recipe instanceof RotaryKilnRecipe rk) {
                scannedRecipes++;
                ItemStack out = rk.itemOutput.get();
                if (out.isEmpty()) {
                    skippedRecipes++;
                    continue;
                }
                List<ItemOut> outs = List.of(new ItemOut(out.getItem(), Math.max(1, out.getCount()), false));
                long energy = (long) Math.max(0, rk.getHeatRequired()) * kilnHeatToFe;
                double inCnt = Math.max(1, rk.itemIn.getCount());
                for (Item item : uniqueItems(rk.itemIn.getBaseIngredient())) {
                    addItemStep(itemSteps, new ProcStep(
                            StepKind.ROTARY_KILN, id, item, inCnt, Fluids.EMPTY, 0.0,
                            List.of(), List.of(), outs, List.of(),
                            energy, Math.max(1, rk.getTotalProcessTime()), true, false
                    ));
                }
            } else if (recipe instanceof PelletizerRecipe pr) {
                scannedRecipes++;
                ItemStack out = pr.itemOutput.get();
                if (out.isEmpty()) {
                    skippedRecipes++;
                    continue;
                }
                List<ItemOut> outs = List.of(new ItemOut(out.getItem(), Math.max(1, out.getCount()), false));
                long energy = Math.max(0, pr.getTotalProcessEnergy()) + binderFe;
                double inCnt = Math.max(1, pr.itemIn.getCount());
                for (Item item : uniqueItems(pr.itemIn.getBaseIngredient())) {
                    addItemStep(itemSteps, new ProcStep(
                            StepKind.PELLETIZER, id, item, inCnt, Fluids.EMPTY, 0.0,
                            List.of(), List.of(), outs, List.of(),
                            energy, Math.max(1, pr.getTotalProcessTime()), true, false
                    ));
                }
            } else if (recipe instanceof ChemicalRecipe cr) {
                scannedRecipes++;
                ItemStack outItem = cr.itemOutput.get();
                FluidStack outFluid = cr.fluidOutput;
                if (outItem.isEmpty() && outFluid.isEmpty()) {
                    skippedRecipes++;
                    continue;
                }
                List<ItemOut> outs = new ArrayList<>();
                if (!outItem.isEmpty()) {
                    outs.add(new ItemOut(outItem.getItem(), Math.max(1, outItem.getCount()), false));
                }
                List<FluidOut> fOuts = new ArrayList<>();
                if (!outFluid.isEmpty()) {
                    boolean recovered = isAcidOrBaseFluid(outFluid.getFluid());
                    fOuts.add(new FluidOut(outFluid.getFluid(), outFluid.getAmount(), recovered));
                }

                List<FluidIn> allFluids = new ArrayList<>();
                long waterFe = 0;
                for (SizedFluidIngredient sfi : cr.fluidIn) {
                    if (sfi == null || sfi.amount() <= 0) {
                        continue;
                    }
                    FluidStack[] matches = sfi.getFluids();
                    if (matches.length == 0) {
                        continue;
                    }
                    Fluid f = matches[0].getFluid();
                    if (f == Fluids.EMPTY) {
                        continue;
                    }
                    if (freeWater && f == waterFluid) {
                        waterFe += Math.round((sfi.amount() / 100.0) * waterFePer100Mb);
                    } else {
                        allFluids.add(new FluidIn(f, sfi.amount()));
                    }
                }

                long energy = Math.max(0, cr.getTotalProcessEnergy()) + waterFe;
                int time = Math.max(1, cr.getTotalProcessTime());

                boolean hasItemInput = cr.itemInput != null && cr.itemInput.getCount() > 0 && !cr.itemInput.hasNoMatchingItems();
                if (hasItemInput) {
                    double inCnt = Math.max(1, cr.itemInput.getCount());
                    for (Item item : uniqueItems(cr.itemInput.getBaseIngredient())) {
                        addItemStep(itemSteps, new ProcStep(
                                StepKind.CHEMICAL, id, item, inCnt, Fluids.EMPTY, 0.0,
                                allFluids, List.of(), outs, fOuts, energy, time, false, true
                        ));
                    }
                } else {
                    // Fluid-only chemical reaction: index by slurry/brine primary fluid!
                    for (FluidIn fi : allFluids) {
                        if (isIntermediateSlurryOrBrine(fi.fluid())) {
                            List<FluidIn> others = new ArrayList<>();
                            for (FluidIn o : allFluids) {
                                if (o != fi) {
                                    others.add(o);
                                }
                            }
                            addFluidStep(fluidSteps, new ProcStep(
                                    StepKind.CHEMICAL, id, Items.AIR, 0.0, fi.fluid(), fi.amountMb(),
                                    others, List.of(), outs, fOuts, energy, time, false, true
                            ));
                        }
                    }
                }
            } else if (recipe instanceof CentrifugeRecipe cf) {
                scannedRecipes++;
                if (cf.fluidIn == null || cf.fluidIn.amount() <= 0) {
                    skippedRecipes++;
                    continue;
                }
                List<ItemOut> outs = new ArrayList<>();
                ItemStack outItem = cf.itemOutput.get();
                if (!outItem.isEmpty()) {
                    outs.add(new ItemOut(outItem.getItem(), Math.max(1, outItem.getCount()), false));
                }
                List<FluidOut> fOuts = new ArrayList<>();
                FluidStack f1 = cf.primaryFluidOutput.get();
                if (!f1.isEmpty()) {
                    fOuts.add(new FluidOut(f1.getFluid(), f1.getAmount(), isAcidOrBaseFluid(f1.getFluid())));
                }
                FluidStack f2 = cf.secondaryFluidOutput.get();
                if (!f2.isEmpty()) {
                    fOuts.add(new FluidOut(f2.getFluid(), f2.getAmount(), isAcidOrBaseFluid(f2.getFluid())));
                }
                if (outs.isEmpty() && fOuts.isEmpty()) {
                    skippedRecipes++;
                    continue;
                }
                long energy = Math.max(0, cf.getTotalProcessEnergy());
                int time = Math.max(1, cf.getTotalProcessTime());
                for (Fluid fluid : uniqueFluids(cf.fluidIn)) {
                    addFluidStep(fluidSteps, new ProcStep(
                            StepKind.CENTRIFUGE, id, Items.AIR, 0.0, fluid, cf.fluidIn.amount(),
                            List.of(), List.of(), outs, fOuts, energy, time, false, true
                    ));
                }
            } else if (recipe instanceof CrystallizerRecipe cy) {
                scannedRecipes++;
                if (cy.fluidIn == null || cy.fluidIn.amount() <= 0) {
                    skippedRecipes++;
                    continue;
                }
                List<ItemOut> outs = new ArrayList<>();
                ItemStack outItem = cy.itemOutput.get();
                if (!outItem.isEmpty()) {
                    outs.add(new ItemOut(outItem.getItem(), Math.max(1, outItem.getCount()), false));
                }
                List<FluidOut> fOuts = new ArrayList<>();
                FluidStack recFluid = cy.fluidOutput.get();
                if (!recFluid.isEmpty()) {
                    fOuts.add(new FluidOut(recFluid.getFluid(), recFluid.getAmount(), true));
                }
                long energy = Math.max(0, cy.getTotalProcessEnergy());
                int time = Math.max(1, cy.getTotalProcessTime());
                for (Fluid fluid : uniqueFluids(cy.fluidIn)) {
                    addFluidStep(fluidSteps, new ProcStep(
                            StepKind.CRYSTALLIZER, id, Items.AIR, 0.0, fluid, cy.fluidIn.amount(),
                            List.of(), List.of(), outs, fOuts, energy, time, false, true
                    ));
                }
            } else if (recipe instanceof BulkBlastFurnaceRecipe bbf) {
                scannedRecipes++;
                if (bbf.oreInput == null || bbf.meltPerUnit == null || bbf.meltPerUnit.isEmpty()) {
                    skippedRecipes++;
                    continue;
                }
                // Always operate at full 1.0x efficiency (ignore minYield..maxYield thermal loss).
                List<FluidOut> fOuts = List.of(new FluidOut(bbf.meltPerUnit.getFluid(), bbf.meltPerUnit.getAmount(), false));
                List<StepAdditive> adds = new ArrayList<>();
                if (bbf.fluxRatio > 0f && defaultFluxItem != Items.AIR) {
                    adds.add(new StepAdditive(Ingredient.of(defaultFluxItem), bbf.fluxRatio, defaultFluxItem));
                }
                long energy = Math.round(bbf.cokeRatio * cokeToFe) + (long) Math.max(0, bbf.getHeatRequired()) * blastHeatToFe;
                double inCnt = Math.max(1, bbf.oreInput.getCount());
                for (Item item : uniqueItems(bbf.oreInput.getBaseIngredient())) {
                    addItemStep(itemSteps, new ProcStep(
                            StepKind.BULK_BLAST, id, item, inCnt, Fluids.EMPTY, 0.0,
                            List.of(), adds, List.of(), fOuts,
                            energy, Math.max(1, bbf.getTotalProcessTime()), true, false
                    ));
                }
            } else if (recipe instanceof ArcFurnaceRecipe af) {
                scannedRecipes++;
                if (shouldSkipArcRecipe(id, af)) {
                    skippedRecipes++;
                    continue;
                }
                List<ItemStack> outStacks = af.output.get();
                if (outStacks.isEmpty()) {
                    skippedRecipes++;
                    continue;
                }
                // Skip multi-alloy recipes requiring ingot additives to keep ore processing focused.
                if (isAlloyingArcRecipe(af)) {
                    skippedRecipes++;
                    continue;
                }
                List<ItemOut> outs = new ArrayList<>();
                for (ItemStack s : outStacks) {
                    if (!s.isEmpty()) {
                        outs.add(new ItemOut(s.getItem(), Math.max(1, s.getCount()), false));
                    }
                }
                Map<Item, Double> returnedChance = new HashMap<>();
                for (StackWithChance sc : af.secondaryOutputs) {
                    ItemStack s = sc.stack().get();
                    if (!s.isEmpty() && sc.chance() > 0f) {
                        // Fold probabilistic additive returns directly into net additive consumption!
                        boolean matchedAdditive = false;
                        for (IngredientWithSize add : af.additives) {
                            if (add.testIgnoringSize(s)) {
                                returnedChance.merge(s.getItem(), (double) (sc.chance() * s.getCount()), Double::sum);
                                matchedAdditive = true;
                                break;
                            }
                        }
                        if (!matchedAdditive) {
                            outs.add(new ItemOut(s.getItem(), s.getCount() * sc.chance(), true));
                        }
                    }
                }
                List<StepAdditive> adds = new ArrayList<>();
                for (IngredientWithSize add : af.additives) {
                    ItemStack[] items = add.getMatchingStacks();
                    if (items.length == 0) {
                        continue;
                    }
                    Item disp = items[0].getItem();
                    double rawCount = add.getCount();
                    double returnAmt = returnedChance.getOrDefault(disp, 0.0);
                    double netAmt = Math.max(0.0, rawCount - returnAmt);
                    if (netAmt > 0.001) {
                        adds.add(new StepAdditive(add.getBaseIngredient(), netAmt, disp));
                    }
                }
                long energy = Math.max(0, af.getTotalProcessEnergy()) + electrodeFe;
                int time = Math.max(1, af.getTotalProcessTime());
                double inCnt = Math.max(1, af.input.getCount());
                for (Item item : uniqueItems(af.input.getBaseIngredient())) {
                    addItemStep(itemSteps, new ProcStep(
                            StepKind.ARC_FURNACE, id, item, inCnt, Fluids.EMPTY, 0.0,
                            List.of(), adds, outs, List.of(), energy, time, true, false
                    ));
                }
            }
        }

        // Discover minerals from IG ore items & map every grade input to its clean mineral base node
        Map<String, Item> mineralBaseNode = new LinkedHashMap<>();
        Map<Item, Double> gradeMultipliers = new HashMap<>();
        Map<Item, String> itemToMineral = new HashMap<>();

        for (Item item : BuiltInRegistries.ITEM) {
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
            if (!"immersivegeology".equals(id.getNamespace())) {
                continue;
            }
            if (overrides.disabledInputs().contains(id)) {
                blacklistHits++;
                continue;
            }
            String path = id.getPath();
            if (path.startsWith("dirty_crushed_ore_")) {
                String mineral = path.substring("dirty_crushed_ore_".length());
                if (skipCoal && COAL_MINERALS.contains(mineral)) {
                    continue;
                }
                mineralBaseNode.put(mineral, item);
                gradeMultipliers.put(item, yieldCrushed);
                itemToMineral.put(item, mineral);
            }
        }

        // Map poor / normal / rich / crushed grades to their mineral
        for (Item item : BuiltInRegistries.ITEM) {
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
            if (!"immersivegeology".equals(id.getNamespace())) {
                continue;
            }
            if (overrides.disabledInputs().contains(id)) {
                continue;
            }
            String path = id.getPath();
            String mineral = null;
            double mult = 1.0;
            if (path.startsWith("poor_ore_")) {
                mineral = path.substring("poor_ore_".length());
                mult = yieldPoor;
            } else if (path.startsWith("normal_ore_")) {
                mineral = path.substring("normal_ore_".length());
                mult = yieldNormal;
            } else if (path.startsWith("rich_ore_")) {
                mineral = path.substring("rich_ore_".length());
                mult = yieldRich;
            } else if (path.startsWith("crushed_ore_")) {
                mineral = path.substring("crushed_ore_".length());
                mult = yieldCrushed;
            }
            if (mineral != null && mineralBaseNode.containsKey(mineral)) {
                gradeMultipliers.put(item, mult);
                itemToMineral.put(item, mineral);
            }
        }

        // Expand Inventory-Bag DAG per mineral
        List<CompiledOreRoute> allRoutes = new ArrayList<>();
        Map<String, List<CompiledOreRoute>> routesByMineral = new LinkedHashMap<>();
        Set<Item> knownAdditives = new HashSet<>();
        int overrideCount = 0;

        for (Map.Entry<String, Item> entry : mineralBaseNode.entrySet()) {
            String mineral = entry.getKey();
            if (overrides.replacedMinerals().contains(mineral)) {
                continue;
            }
            Item startItem = entry.getValue();
            List<CompiledOreRoute> routes = expandMineralRoutes(
                    mineral,
                    startItem,
                    itemSteps,
                    fluidSteps,
                    moldRegistry,
                    wasteFluid,
                    so2Fluid,
                    fluidCostMult,
                    additiveCostMult,
                    energyMult,
                    timeMult,
                    minTicks,
                    overrides.disabledRouteIds()
            );
            if (!routes.isEmpty()) {
                routesByMineral.put(mineral, routes);
                allRoutes.addAll(routes);
                for (CompiledOreRoute r : routes) {
                    for (CompiledOreRoute.AdditiveCost a : r.additives()) {
                        for (ResourceLocation aid : a.acceptedItemIds()) {
                            BuiltInRegistries.ITEM.getOptional(aid).ifPresent(knownAdditives::add);
                        }
                    }
                }
            }
        }

        // Apply datapack manual overrides
        for (CompiledOreRoute override : overrides.overrideRoutes()) {
            if (overrides.disabledRouteIds().contains(override.routeId())) {
                blacklistHits++;
                continue;
            }
            allRoutes.add(override);
            routesByMineral.computeIfAbsent(override.mineralId(), k -> new ArrayList<>()).add(override);
            overrideCount++;
            if (!override.representativeInput().isEmpty()) {
                Item inp = override.representativeInput().getItem();
                itemToMineral.putIfAbsent(inp, override.mineralId());
                gradeMultipliers.putIfAbsent(inp, 1.0);
            }
            for (CompiledOreRoute.AdditiveCost a : override.additives()) {
                for (ResourceLocation aid : a.acceptedItemIds()) {
                    BuiltInRegistries.ITEM.getOptional(aid).ifPresent(knownAdditives::add);
                }
            }
        }

        // Build O(1) input -> route list index
        Map<Item, List<CompiledOreRoute>> routesByInput = new HashMap<>();
        for (Map.Entry<Item, String> e : itemToMineral.entrySet()) {
            List<CompiledOreRoute> list = routesByMineral.get(e.getValue());
            if (list != null && !list.isEmpty()) {
                routesByInput.put(e.getKey(), list);
            }
        }
        // Also ensure override representative inputs directly index their override route
        for (CompiledOreRoute override : overrides.overrideRoutes()) {
            if (!override.representativeInput().isEmpty()) {
                Item inp = override.representativeInput().getItem();
                routesByInput.computeIfAbsent(inp, k -> new ArrayList<>());
                List<CompiledOreRoute> existing = new ArrayList<>(routesByInput.get(inp));
                if (!existing.contains(override)) {
                    existing.add(0, override);
                    routesByInput.put(inp, List.copyOf(existing));
                }
            }
        }

        long elapsedMs = (System.nanoTime() - startNs) / 1_000_000L;
        CompilationStats stats = new CompilationStats(
                allRoutes.size(),
                routesByMineral.size(),
                scannedRecipes,
                skippedRecipes,
                blacklistHits,
                overrideCount,
                moldRegistry.getFluidCount(),
                elapsedMs
        );

        CrustToCosmosCompanion.LOGGER.info(
                "[OreProcessor] Compiled {} routes across {} minerals (scanned={}, skipped={}, blacklist={}, overrides={}, molten={}, {}ms)",
                stats.totalRoutes(), stats.mineralCount(), stats.scannedRecipes(), stats.skippedRecipes(),
                stats.blacklistHits(), stats.overrideRoutes(), stats.moltenMetalCount(), stats.compileTimeMs()
        );

        return new CompilationResult(
                List.copyOf(allRoutes),
                Collections.unmodifiableMap(routesByInput),
                Collections.unmodifiableMap(gradeMultipliers),
                Collections.unmodifiableMap(itemToMineral),
                Collections.unmodifiableSet(knownAdditives),
                moldRegistry,
                stats
        );
    }

    private static List<CompiledOreRoute> expandMineralRoutes(
            String mineral,
            Item startItem,
            Map<Item, List<ProcStep>> itemSteps,
            Map<Fluid, List<ProcStep>> fluidSteps,
            FoundryMoldRegistry moldRegistry,
            Fluid wasteFluid,
            Fluid so2Fluid,
            double fluidCostMult,
            double additiveCostMult,
            double energyMult,
            double timeMult,
            int minTicks,
            Set<ResourceLocation> disabledRouteIds
    ) {
        BagState initial = new BagState();
        initial.items.put(startItem, 1.0);

        List<BagState> completed = new ArrayList<>();
        int[] expansions = {0};

        dfsExpand(initial, 0, itemSteps, fluidSteps, moldRegistry, wasteFluid, so2Fluid, completed, expansions);

        if (completed.isEmpty()) {
            return List.of();
        }

        // Convert BagStates to CompiledOreRoutes
        ItemStack repInput = new ItemStack(
                BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("immersivegeology", "normal_ore_" + mineral))
                        .orElse(startItem)
        );

        Map<String, CompiledOreRoute> deduped = new LinkedHashMap<>();
        for (BagState bag : completed) {
            CompiledOreRoute route = finalizeBag(
                    mineral, repInput, bag, moldRegistry,
                    fluidCostMult, additiveCostMult, energyMult, timeMult, minTicks
            );
            if (route == null || disabledRouteIds.contains(route.routeId())) {
                continue;
            }
            String sig = routeSignature(route);
            CompiledOreRoute prev = deduped.get(sig);
            if (prev == null || isStrictlyBetter(route, prev)) {
                deduped.put(sig, route);
            }
        }

        List<CompiledOreRoute> pruned = pruneDominated(new ArrayList<>(deduped.values()));
        pruned.sort(Comparator.comparingInt(CompiledOreRoute::priorityScore).reversed()
                .thenComparingLong(CompiledOreRoute::baseEnergy));

        if (pruned.size() > MAX_FINAL_ROUTES_PER_MINERAL) {
            pruned = new ArrayList<>(pruned.subList(0, MAX_FINAL_ROUTES_PER_MINERAL));
        }

        // Assign clean, stable routeIds (add suffix when multiple routes share category)
        Map<String, Integer> catIndex = new HashMap<>();
        List<CompiledOreRoute> finalRoutes = new ArrayList<>(pruned.size());
        for (CompiledOreRoute r : pruned) {
            String key = r.category().getId();
            int idx = catIndex.merge(key, 1, Integer::sum);
            String path = "auto/" + mineral + "/" + key + "_" + idx;
            ResourceLocation cleanId = ResourceLocation.fromNamespaceAndPath(CrustToCosmosCompanion.MODID, path);
            if (disabledRouteIds.contains(cleanId)) {
                continue;
            }
            finalRoutes.add(new CompiledOreRoute(
                    cleanId, r.mineralId(), r.category(), r.representativeInput(),
                    r.additives(), r.fluidInputs(), r.primaryOutputs(), r.byproducts(),
                    r.moltenOutputs(), r.fluidOutputs(), r.baseEnergy(), r.baseTimeTicks(),
                    r.stepTrace(), r.priorityScore()
            ));
        }
        return List.copyOf(finalRoutes);
    }

    private static void dfsExpand(
            BagState bag,
            int depth,
            Map<Item, List<ProcStep>> itemSteps,
            Map<Fluid, List<ProcStep>> fluidSteps,
            FoundryMoldRegistry moldRegistry,
            Fluid wasteFluid,
            Fluid so2Fluid,
            List<BagState> completed,
            int[] expansions
    ) {
        if (completed.size() >= MAX_RAW_ROUTES_PER_MINERAL || expansions[0] >= MAX_EXPANSIONS_PER_MINERAL) {
            return;
        }
        expansions[0]++;

        // Pick one expandable node from the bag (slurry/intermediate fluids first, then non-terminal items)
        Fluid expandableFluid = null;
        for (Map.Entry<Fluid, Double> e : bag.fluids.entrySet()) {
            Fluid f = e.getKey();
            if (e.getValue() <= 0.001 || f == wasteFluid || f == so2Fluid) {
                continue;
            }
            if (moldRegistry.canCast(f)) {
                continue;
            }
            List<ProcStep> steps = fluidSteps.get(f);
            if (steps != null && !steps.isEmpty()) {
                expandableFluid = f;
                break;
            }
        }

        if (expandableFluid != null && depth < MAX_DEPTH) {
            double available = bag.fluids.get(expandableFluid);
            List<ProcStep> steps = fluidSteps.get(expandableFluid);
            boolean appliedAny = false;
            for (ProcStep step : steps) {
                String key = step.shortLabel();
                if (bag.usedStepKeys.contains(key)) {
                    continue;
                }
                double scale = available / step.fluidInAmount;
                BagState next = bag.copy();
                next.fluids.remove(expandableFluid);
                applyStep(next, step, scale, moldRegistry, wasteFluid, so2Fluid);
                appliedAny = true;
                dfsExpand(next, depth + 1, itemSteps, fluidSteps, moldRegistry, wasteFluid, so2Fluid, completed, expansions);
            }
            if (appliedAny) {
                return;
            }
        }

        Item expandableItem = null;
        for (Map.Entry<Item, Double> e : bag.items.entrySet()) {
            Item item = e.getKey();
            if (e.getValue() <= 0.001 || isTerminalItem(item)) {
                continue;
            }
            List<ProcStep> steps = itemSteps.get(item);
            if (steps != null && !steps.isEmpty()) {
                expandableItem = item;
                break;
            }
        }

        if (expandableItem != null && depth < MAX_DEPTH) {
            double available = bag.items.get(expandableItem);
            List<ProcStep> steps = filterPreferredItemSteps(itemSteps.get(expandableItem), depth);
            boolean appliedAny = false;
            for (ProcStep step : steps) {
                String key = step.shortLabel();
                if (bag.usedStepKeys.contains(key)) {
                    continue;
                }
                double scale = available / step.itemInCount;
                BagState next = bag.copy();
                next.items.remove(expandableItem);
                applyStep(next, step, scale, moldRegistry, wasteFluid, so2Fluid);
                appliedAny = true;
                dfsExpand(next, depth + 1, itemSteps, fluidSteps, moldRegistry, wasteFluid, so2Fluid, completed, expansions);
            }
            if (appliedAny) {
                return;
            }
        }

        // Terminal state reached: record if anything useful was produced
        if (!bag.trace.isEmpty() && (!bag.moltenOutputs.isEmpty() || !bag.items.isEmpty() || !bag.fluids.isEmpty())) {
            completed.add(bag);
        }
    }

    private static List<ProcStep> filterPreferredItemSteps(List<ProcStep> steps, int depth) {
        if (steps.size() <= 1) {
            return steps;
        }
        // Avoid redundant crushed_ore -> crusher -> grit -> ballmill -> powder if direct ballmill exists!
        boolean hasDirectBallmill = false;
        for (ProcStep s : steps) {
            if (s.kind == StepKind.BALLMILL) {
                hasDirectBallmill = true;
                break;
            }
        }
        if (hasDirectBallmill) {
            List<ProcStep> filtered = new ArrayList<>();
            for (ProcStep s : steps) {
                if (s.kind != StepKind.CRUSHER) {
                    filtered.add(s);
                }
            }
            if (!filtered.isEmpty()) {
                return filtered;
            }
        }
        return steps;
    }

    private static void applyStep(
            BagState bag,
            ProcStep step,
            double scale,
            FoundryMoldRegistry moldRegistry,
            Fluid wasteFluid,
            Fluid so2Fluid
    ) {
        bag.usedStepKeys.add(step.shortLabel());
        bag.trace.add(step.shortLabel());
        bag.totalEnergy += step.energyFe * scale;
        bag.totalTime += step.timeTicks * scale;
        if (step.isPyro) {
            bag.sawPyro = true;
        }
        if (step.isHydro) {
            bag.sawHydro = true;
        }

        for (FluidIn fi : step.extraFluidsIn) {
            bag.netFluidIn.merge(fi.fluid(), fi.amountMb() * scale, Double::sum);
        }
        for (StepAdditive add : step.additives) {
            AdditiveAccum acc = bag.additives.get(add.primaryDisplay());
            if (acc == null) {
                bag.additives.put(add.primaryDisplay(), new AdditiveAccum(add.ingredient(), add.primaryDisplay(), add.count() * scale));
            } else {
                acc.amount += add.count() * scale;
            }
        }
        for (ItemOut io : step.itemOuts) {
            if (io.byproduct()) {
                bag.byproducts.merge(io.item(), io.count() * scale, Double::sum);
            } else {
                bag.items.merge(io.item(), io.count() * scale, Double::sum);
            }
        }
        for (FluidOut fo : step.fluidOuts) {
            double amt = fo.amountMb() * scale;
            Fluid f = fo.fluid();
            if (moldRegistry.canCast(f)) {
                bag.moltenOutputs.merge(f, amt, Double::sum);
            } else if (fo.recoveredAcid() && f != wasteFluid && f != so2Fluid) {
                // Track recovered acid/base to cancel upstream demand; surplus becomes fluid output.
                bag.netFluidRecovered.merge(f, amt, Double::sum);
            } else {
                bag.fluids.merge(f, amt, Double::sum);
            }
        }
    }

    private static CompiledOreRoute finalizeBag(
            String mineral,
            ItemStack repInput,
            BagState bag,
            FoundryMoldRegistry moldRegistry,
            double fluidCostMult,
            double additiveCostMult,
            double energyMult,
            double timeMult,
            int minTicks
    ) {
        // 1. Net fluid consumption & surplus output recovery loop
        List<FluidStack> fluidInputs = new ArrayList<>();
        List<FluidStack> fluidOutputs = new ArrayList<>();

        Set<Fluid> allTrackedFluids = new LinkedHashSet<>();
        allTrackedFluids.addAll(bag.netFluidIn.keySet());
        allTrackedFluids.addAll(bag.netFluidRecovered.keySet());
        for (Fluid f : allTrackedFluids) {
            double in = bag.netFluidIn.getOrDefault(f, 0.0);
            double rec = bag.netFluidRecovered.getOrDefault(f, 0.0);
            if (in > rec + 0.5) {
                int netMb = roundUpTo5((in - rec) * fluidCostMult);
                if (netMb > 0) {
                    fluidInputs.add(new FluidStack(f, netMb));
                }
            } else if (rec > in + 0.5) {
                int surplusMb = Math.max(1, (int) Math.round(rec - in));
                fluidOutputs.add(new FluidStack(f, surplusMb));
            }
        }
        for (Map.Entry<Fluid, Double> e : bag.fluids.entrySet()) {
            int mb = (int) Math.round(e.getValue());
            if (mb > 0) {
                fluidOutputs.add(new FluidStack(e.getKey(), mb));
            }
        }

        // 2. Solid additives with reduction multiplier
        List<CompiledOreRoute.AdditiveCost> additives = new ArrayList<>();
        for (AdditiveAccum acc : bag.additives.values()) {
            double net = acc.amount * additiveCostMult;
            if (net > 0.001) {
                additives.add(CompiledOreRoute.AdditiveCost.ofIngredient(acc.ingredient, round3(net)));
            }
        }

        // 3. Primary items, byproducts & molten pools
        List<CompiledOreRoute.ChancedItem> primaryOutputs = new ArrayList<>();
        for (Map.Entry<Item, Double> e : bag.items.entrySet()) {
            if (e.getValue() > 0.001) {
                primaryOutputs.add(new CompiledOreRoute.ChancedItem(new ItemStack(e.getKey()), round3(e.getValue())));
            }
        }
        List<CompiledOreRoute.ChancedItem> byproducts = new ArrayList<>();
        for (Map.Entry<Item, Double> e : bag.byproducts.entrySet()) {
            if (e.getValue() > 0.001) {
                byproducts.add(new CompiledOreRoute.ChancedItem(new ItemStack(e.getKey()), round3(e.getValue())));
            }
        }
        List<CompiledOreRoute.MoltenOutput> moltenOutputs = new ArrayList<>();
        for (Map.Entry<Fluid, Double> e : bag.moltenOutputs.entrySet()) {
            if (e.getValue() > 0.5) {
                moltenOutputs.add(new CompiledOreRoute.MoltenOutput(e.getKey(), round3(e.getValue())));
            }
        }

        if (primaryOutputs.isEmpty() && moltenOutputs.isEmpty() && byproducts.isEmpty() && fluidOutputs.isEmpty()) {
            return null;
        }
        // Keep fluid inputs within the 6-tank hardware limit!
        if (fluidInputs.size() > 6 || additives.size() > 4) {
            return null;
        }

        CompiledOreRoute.RouteCategory cat;
        if (bag.sawPyro && bag.sawHydro) {
            cat = CompiledOreRoute.RouteCategory.HYBRID;
        } else if (bag.sawHydro) {
            cat = CompiledOreRoute.RouteCategory.HYDRO;
        } else {
            cat = CompiledOreRoute.RouteCategory.PYRO;
        }

        long baseEnergy = Math.max(1_000L, Math.round(bag.totalEnergy * energyMult));
        int baseTime = Math.max(minTicks, (int) Math.round(bag.totalTime * timeMult));

        int score = 0;
        if (!moltenOutputs.isEmpty()) {
            score += 500;
        }
        for (CompiledOreRoute.ChancedItem ci : primaryOutputs) {
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(ci.stack().getItem());
            if (id.getPath().contains("ingot")) {
                score += (int) Math.round(450 * ci.expectedCount());
            } else if (id.getPath().contains("crystal")) {
                score += (int) Math.round(350 * ci.expectedCount());
            } else if (id.getPath().contains("metal_oxide")) {
                score += (int) Math.round(250 * ci.expectedCount());
            } else {
                score += (int) Math.round(100 * ci.expectedCount());
            }
        }
        score += byproducts.size() * 40;
        score += fluidOutputs.size() * 20;
        score -= fluidInputs.size() * 15;
        score -= additives.size() * 10;

        ResourceLocation tempId = ResourceLocation.fromNamespaceAndPath(
                CrustToCosmosCompanion.MODID, "auto/" + mineral + "/" + cat.getId());

        return new CompiledOreRoute(
                tempId, mineral, cat, repInput,
                List.copyOf(additives),
                List.copyOf(fluidInputs),
                List.copyOf(primaryOutputs),
                List.copyOf(byproducts),
                List.copyOf(moltenOutputs),
                List.copyOf(fluidOutputs),
                baseEnergy, baseTime,
                List.copyOf(bag.trace),
                score
        );
    }

    private static List<CompiledOreRoute> pruneDominated(List<CompiledOreRoute> routes) {
        List<CompiledOreRoute> result = new ArrayList<>();
        for (int i = 0; i < routes.size(); i++) {
            CompiledOreRoute a = routes.get(i);
            boolean dominated = false;
            for (int j = 0; j < routes.size(); j++) {
                if (i == j) {
                    continue;
                }
                CompiledOreRoute b = routes.get(j);
                if (dominates(b, a)) {
                    dominated = true;
                    break;
                }
            }
            if (!dominated) {
                result.add(a);
            }
        }
        return result;
    }

    private static boolean dominates(CompiledOreRoute better, CompiledOreRoute worse) {
        if (!samePrimaryOutputSet(better, worse)) {
            return false;
        }
        double betterYield = totalPrimaryYield(better);
        double worseYield = totalPrimaryYield(worse);
        if (betterYield + 0.001 < worseYield) {
            return false;
        }
        if (better.fluidInputs().size() > worse.fluidInputs().size()) {
            return false;
        }
        if (better.additives().size() > worse.additives().size()) {
            return false;
        }
        boolean strictlyBetter = betterYield > worseYield + 0.01
                || better.baseEnergy() < worse.baseEnergy()
                || better.fluidInputs().size() < worse.fluidInputs().size()
                || better.additives().size() < worse.additives().size();
        return strictlyBetter && better.baseEnergy() <= worse.baseEnergy() * 1.15;
    }

    private static boolean isStrictlyBetter(CompiledOreRoute a, CompiledOreRoute b) {
        if (a.priorityScore() != b.priorityScore()) {
            return a.priorityScore() > b.priorityScore();
        }
        return a.baseEnergy() < b.baseEnergy();
    }

    private static String routeSignature(CompiledOreRoute r) {
        StringBuilder sb = new StringBuilder();
        sb.append(r.category().getId()).append('|');
        List<String> keys = new ArrayList<>();
        for (CompiledOreRoute.ChancedItem ci : r.primaryOutputs()) {
            keys.add("I:" + BuiltInRegistries.ITEM.getKey(ci.stack().getItem()));
        }
        for (CompiledOreRoute.MoltenOutput mo : r.moltenOutputs()) {
            keys.add("M:" + BuiltInRegistries.FLUID.getKey(mo.fluid()));
        }
        Collections.sort(keys);
        sb.append(String.join(",", keys));
        sb.append("|FI:").append(r.fluidInputs().size());
        sb.append("|AD:").append(r.additives().size());
        return sb.toString();
    }

    private static boolean samePrimaryOutputSet(CompiledOreRoute a, CompiledOreRoute b) {
        Set<String> sa = new HashSet<>();
        for (CompiledOreRoute.ChancedItem ci : a.primaryOutputs()) {
            sa.add("I:" + BuiltInRegistries.ITEM.getKey(ci.stack().getItem()));
        }
        for (CompiledOreRoute.MoltenOutput mo : a.moltenOutputs()) {
            sa.add("M:" + BuiltInRegistries.FLUID.getKey(mo.fluid()));
        }
        Set<String> sb = new HashSet<>();
        for (CompiledOreRoute.ChancedItem ci : b.primaryOutputs()) {
            sb.add("I:" + BuiltInRegistries.ITEM.getKey(ci.stack().getItem()));
        }
        for (CompiledOreRoute.MoltenOutput mo : b.moltenOutputs()) {
            sb.add("M:" + BuiltInRegistries.FLUID.getKey(mo.fluid()));
        }
        return sa.equals(sb);
    }

    private static double totalPrimaryYield(CompiledOreRoute r) {
        double sum = 0.0;
        for (CompiledOreRoute.ChancedItem ci : r.primaryOutputs()) {
            sum += ci.expectedCount();
        }
        for (CompiledOreRoute.MoltenOutput mo : r.moltenOutputs()) {
            sum += mo.amountMb() / 144.0;
        }
        return sum;
    }

    private static boolean isTerminalItem(Item item) {
        String path = BuiltInRegistries.ITEM.getKey(item).getPath();
        return path.startsWith("ingot_") || path.endsWith("_ingot")
                || path.equals("fertilizer")
                || path.equals("powder_cryolite");
    }

    private static boolean isCrusherOreToDirty(CrusherRecipe cr) {
        ItemStack out = cr.output.get();
        if (!out.isEmpty() && BuiltInRegistries.ITEM.getKey(out.getItem()).getPath().startsWith("dirty_crushed_ore_")) {
            return true;
        }
        for (Item item : uniqueItems(cr.input)) {
            String path = BuiltInRegistries.ITEM.getKey(item).getPath();
            if (path.startsWith("poor_ore_") || path.startsWith("normal_ore_") || path.startsWith("rich_ore_")) {
                return true;
            }
        }
        return false;
    }

    private static boolean shouldSkipArcRecipe(ResourceLocation id, ArcFurnaceRecipe af) {
        String path = id.getPath();
        if (path.startsWith("recycle_") || path.contains("extraction") || path.contains("rusty_metal")) {
            return true;
        }
        if (af.specialRecipeType != null && !af.specialRecipeType.isBlank()) {
            return true;
        }
        for (Item item : uniqueItems(af.input.getBaseIngredient())) {
            String ip = BuiltInRegistries.ITEM.getKey(item).getPath();
            if (ip.contains("rusty_metal") || ip.startsWith("gear_") || ip.startsWith("plate_")
                    || ip.startsWith("rod_") || ip.startsWith("wire_") || ip.startsWith("sheetmetal_")) {
                return true;
            }
        }
        return false;
    }

    private static boolean isAlloyingArcRecipe(ArcFurnaceRecipe af) {
        for (IngredientWithSize add : af.additives) {
            for (ItemStack s : add.getMatchingStacks()) {
                String path = BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
                if (path.startsWith("ingot_") || path.endsWith("_ingot")) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isAcidOrBaseFluid(Fluid fluid) {
        String path = BuiltInRegistries.FLUID.getKey(fluid).getPath();
        if (path.contains("slurry") || path.contains("waste") || path.contains("sulfur_dioxide")) {
            return false;
        }
        return path.contains("acid") || path.contains("hydroxide") || path.contains("ammonia")
                || path.contains("aqua_regia") || path.contains("brine") || path.equals("water");
    }

    private static boolean isIntermediateSlurryOrBrine(Fluid fluid) {
        String path = BuiltInRegistries.FLUID.getKey(fluid).getPath();
        return path.contains("slurry") || path.contains("brine") || path.contains("solution_");
    }

    private static Item resolveDefaultFluxItem(RecipeManager recipeManager) {
        for (RecipeHolder<?> holder : recipeManager.getRecipes()) {
            if (holder.value() instanceof BulkBlastFluxRecipe flux) {
                ItemStack[] items = flux.input.getItems();
                if (items.length > 0) {
                    return items[0].getItem();
                }
            }
        }
        return BuiltInRegistries.ITEM.getOptional(CALCIUM_OXIDE_ID).orElse(Items.AIR);
    }

    private static void addItemStep(Map<Item, List<ProcStep>> map, ProcStep step) {
        map.computeIfAbsent(step.primaryItemIn, k -> new ArrayList<>()).add(step);
    }

    private static void addFluidStep(Map<Fluid, List<ProcStep>> map, ProcStep step) {
        map.computeIfAbsent(step.primaryFluidIn, k -> new ArrayList<>()).add(step);
    }

    private static List<Item> uniqueItems(Ingredient ing) {
        if (ing == null || ing.isEmpty()) {
            return List.of();
        }
        Set<Item> set = new LinkedHashSet<>();
        for (ItemStack s : ing.getItems()) {
            if (!s.isEmpty()) {
                set.add(s.getItem());
            }
        }
        return new ArrayList<>(set);
    }

    private static List<Fluid> uniqueFluids(SizedFluidIngredient sfi) {
        if (sfi == null) {
            return List.of();
        }
        Set<Fluid> set = new LinkedHashSet<>();
        for (FluidStack fs : sfi.getFluids()) {
            if (!fs.isEmpty() && fs.getFluid() != Fluids.EMPTY) {
                set.add(fs.getFluid());
            }
        }
        return new ArrayList<>(set);
    }

    private static int roundUpTo5(double value) {
        int raw = (int) Math.ceil(value);
        if (raw <= 0) {
            return 0;
        }
        return ((raw + 4) / 5) * 5;
    }

    private static double round3(double v) {
        return Math.round(v * 1000.0) / 1000.0;
    }
}
