package com.xnfu.crust_to_cosmos.compat.jei;

import blusunrize.immersiveengineering.common.util.compat.jei.JEIRecipeTypes;
import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import com.xnfu.crust_to_cosmos.feature.advanced.AdvancedMachine;
import com.xnfu.crust_to_cosmos.feature.ieext.common.IeExtRegistration;
import com.xnfu.crust_to_cosmos.feature.ieext.processor.ProcessorMode;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.compiler.CompiledOreRoute;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.compiler.OreProcessorRecipeCache;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.multiblock.OreProcessorRegistration;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLPaths;

import java.nio.file.Path;
import java.util.List;

/**
 * Soft-dependency JEI plugin for folded ore routes and IE Extended multiblocks.
 */
@JeiPlugin
public class CtcJeiPlugin implements IModPlugin {
    public static final ResourceLocation PLUGIN_UID =
            ResourceLocation.fromNamespaceAndPath(CrustToCosmosCompanion.MODID, "jei_plugin");

    private static volatile IJeiRuntime activeRuntime;
    private static volatile List<CompiledOreRoute> lastRegisteredRoutes = List.of();

    @Override
    public ResourceLocation getPluginUid() {
        return PLUGIN_UID;
    }

    private static boolean isOreProcessorEnabled() {
        return ModList.get().isLoaded("immersiveengineering")
                && ModList.get().isLoaded("immersivegeology")
                && OreProcessorRegistration.isInitialized();
    }

    private static boolean isIeExtEnabled() {
        return ModList.get().isLoaded("immersiveengineering")
                && IeExtRegistration.isInitialized();
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        if (isOreProcessorEnabled()) {
            registration.addRecipeCategories(new OreProcessorJeiCategory(registration.getJeiHelpers().getGuiHelper()));
        }
        var gui = registration.getJeiHelpers().getGuiHelper();
        registration.addRecipeCategories(new AssociatedVeinJeiCategory(gui));
        if (isIeExtEnabled()) registration.addRecipeCategories(new PrecisionAssemblyJeiCategory(gui));
        registration.addRecipeCategories(new AssemblyJeiCategory(gui));
        for (AdvancedMachine machine : AdvancedMachine.values())
            registration.addRecipeCategories(new AdvancedMachineJeiCategory(machine, gui));
    }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        for (AdvancedMachine machine : AdvancedMachine.values()) {
            var type = AdvancedMachineJeiCategory.typeFor(machine);
            registration.addRecipeCatalyst(new ItemStack(machine.item()), type);
            registration.addRecipeCatalyst(new ItemStack(machine.controller()), type);
        }
        if (isOreProcessorEnabled()) {
            registration.addRecipeCatalyst(new ItemStack(OreProcessorRegistration.MULTIBLOCK.blockItem().get()),
                    OreProcessorJeiCategory.RECIPE_TYPE);
        }
        if (isIeExtEnabled()) {
            ItemStack pa = new ItemStack(IeExtRegistration.PRECISION_ASSEMBLER.blockItem().get());
            ItemStack hp = new ItemStack(IeExtRegistration.HEAVY_PRESS.blockItem().get());
            ItemStack up = new ItemStack(IeExtRegistration.UNIVERSAL_PROCESSOR.blockItem().get());

            registration.addRecipeCatalyst(pa, PrecisionAssemblyJeiCategory.RECIPE_TYPE);

            try {
                registration.addRecipeCatalyst(pa, JEIRecipeTypes.BLUEPRINT);
                registration.addRecipeCatalyst(hp, JEIRecipeTypes.METAL_PRESS);
                for (ProcessorMode mode : ProcessorMode.values()) {
                    registration.addRecipeCatalyst(up, MachineJeiHandlers.processorTypes(mode));
                }
            } catch (Throwable t) {
                CrustToCosmosCompanion.LOGGER.warn("[IeExt] Could not attach IE JEI catalysts: {}", t.getMessage());
            }
        }
    }

    @Override
    public void registerGuiHandlers(IGuiHandlerRegistration registration) {
        MachineJeiHandlers.registerAdvanced(registration);
        if (isOreProcessorEnabled()) {
            MachineJeiHandlers.registerOreProcessor(registration);
        }
        if (isIeExtEnabled()) {
            MachineJeiHandlers.registerIeExt(registration);
        }
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        if (isOreProcessorEnabled()) {
            List<CompiledOreRoute> routes = OreProcessorRecipeCache.getClientRoutes();
            if (!routes.isEmpty()) {
                registration.addRecipes(OreProcessorJeiCategory.RECIPE_TYPE, routes);
                lastRegisteredRoutes = List.copyOf(routes);
            }
        }
        registration.addRecipes(AssemblyJeiCategory.TYPE, List.of(AdvancedMachine.values()));
        List<AssociatedVeinInfo> veins = loadAssociatedVeins();
        if (!veins.isEmpty()) {
            registration.addRecipes(AssociatedVeinJeiCategory.RECIPE_TYPE, veins);
        }
        if (Minecraft.getInstance().level == null) return;
        var manager = Minecraft.getInstance().level.getRecipeManager();
        if (isIeExtEnabled()) {
            var recipes = manager.getAllRecipesFor(IeExtRegistration.PRECISION_ASSEMBLY_TYPE.get());
            if (!recipes.isEmpty()) {
                registration.addRecipes(PrecisionAssemblyJeiCategory.RECIPE_TYPE, recipes);
            }
        }
        for (AdvancedMachine machine : AdvancedMachine.values()) {
            var advanced = manager.getAllRecipesFor(machine.type());
            if (!advanced.isEmpty()) {
                registration.addRecipes(AdvancedMachineJeiCategory.typeFor(machine), advanced);
            }
        }
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime jeiRuntime) {
        if (!isOreProcessorEnabled()) {
            return;
        }
        activeRuntime = jeiRuntime;
        OreProcessorRecipeCache.setClientRefreshListener(CtcJeiPlugin::refreshRoutes);
        List<CompiledOreRoute> current = OreProcessorRecipeCache.getClientRoutes();
        if (!current.isEmpty() && !current.equals(lastRegisteredRoutes)) {
            refreshRoutes(current);
        }
    }

    @Override
    public void onRuntimeUnavailable() {
        if (activeRuntime == null) return;
        activeRuntime = null;
        lastRegisteredRoutes = List.of();
        OreProcessorRecipeCache.setClientRefreshListener(null);
    }

    private static void refreshRoutes(List<CompiledOreRoute> newRoutes) {
        IJeiRuntime runtime = activeRuntime;
        if (runtime == null) {
            return;
        }
        try {
            var recipeManager = runtime.getRecipeManager();
            if (!lastRegisteredRoutes.isEmpty()) {
                recipeManager.hideRecipes(OreProcessorJeiCategory.RECIPE_TYPE, lastRegisteredRoutes);
            }
            if (!newRoutes.isEmpty()) {
                recipeManager.addRecipes(OreProcessorJeiCategory.RECIPE_TYPE, newRoutes);
            }
            lastRegisteredRoutes = List.copyOf(newRoutes);
        } catch (Throwable t) {
            CrustToCosmosCompanion.LOGGER.warn("[OreProcessor] JEI dynamic route refresh warning: {}", t.getMessage());
        }
    }

    private static List<AssociatedVeinInfo> loadAssociatedVeins() {
        try {
            Path dataRoot = FMLPaths.GAMEDIR.get().resolve("kubejs").resolve("data");
            return AssociatedVeinCatalog.load(dataRoot);
        } catch (Throwable t) {
            CrustToCosmosCompanion.LOGGER.warn("[AssociatedVein] Could not read vein definitions: {}", t.getMessage());
            return List.of();
        }
    }
}
