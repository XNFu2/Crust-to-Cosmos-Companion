package com.xnfu.crust_to_cosmos.compat.jei;

import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import com.xnfu.crust_to_cosmos.feature.multiblock.LongEnergyBuffer;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.compiler.CompiledOreRoute;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.compiler.FoundryMoldRegistry;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.compiler.OreProcessorRecipeCache;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.multiblock.OreProcessorRegistration;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.neoforge.NeoForgeTypes;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.fluids.FluidStack;

import java.util.ArrayList;
import java.util.List;

/**
 * JEI recipe category for folded Integrated Ore Processing Plant routes.
 * Lists all ore grades on the input slot (so U-lookup works on poor/normal/rich/crushed)
 * and resolves default cast ingots for molten outputs (so R-lookup works on ingots).
 */
public class OreProcessorJeiCategory implements IRecipeCategory<CompiledOreRoute> {
    public static final ResourceLocation UID =
            ResourceLocation.fromNamespaceAndPath(CrustToCosmosCompanion.MODID, "ore_processing");

    public static final RecipeType<CompiledOreRoute> RECIPE_TYPE =
            new RecipeType<>(UID, CompiledOreRoute.class);

    private static final int WIDTH = 176;
    private static final int HEIGHT = 88;
    private static final String[] ORE_GRADE_PREFIXES = {
            "normal_ore_", "poor_ore_", "rich_ore_", "dirty_crushed_ore_", "crushed_ore_"
    };

    private final IDrawable icon;
    private final IDrawable slotDrawable;

    public OreProcessorJeiCategory(IGuiHelper guiHelper) {
        this.icon = guiHelper.createDrawableItemStack(new ItemStack(OreProcessorRegistration.MULTIBLOCK.blockItem().get()));
        this.slotDrawable = guiHelper.getSlotDrawable();
    }

    @Override
    public RecipeType<CompiledOreRoute> getRecipeType() {
        return RECIPE_TYPE;
    }

    @Override
    public Component getTitle() {
        return Component.translatable("block.crust_to_cosmos.ore_processor");
    }

    @Override
    public int getWidth() {
        return WIDTH;
    }

    @Override
    public int getHeight() {
        return HEIGHT;
    }

    @Override
    public IDrawable getIcon() {
        return icon;
    }

    @Override
    public ResourceLocation getRegistryName(CompiledOreRoute recipe) {
        return recipe.routeId();
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, CompiledOreRoute recipe, IFocusGroup focuses) {
        // Primary input ore: cycle all matching grade variants for JEI U-lookup
        List<ItemStack> inputStacks = collectGradeInputs(recipe);
        builder.addSlot(RecipeIngredientRole.INPUT, 6, 8)
                .setBackground(slotDrawable, -1, -1)
                .addItemStacks(inputStacks)
                .addRichTooltipCallback((view, tooltip) -> tooltip.add(
                        Component.translatable("jei.crust_to_cosmos.ore_processor.grade_hint")
                                .withStyle(ChatFormatting.GOLD)));

        // Solid additives (up to 4)
        for (int i = 0; i < Math.min(4, recipe.additives().size()); i++) {
            CompiledOreRoute.AdditiveCost add = recipe.additives().get(i);
            int ax = 6 + (i % 2) * 18;
            int ay = 28 + (i / 2) * 18;
            builder.addSlot(RecipeIngredientRole.INPUT, ax, ay)
                    .setBackground(slotDrawable, -1, -1)
                    .addItemStack(add.displayStack())
                    .addRichTooltipCallback((view, tooltip) -> tooltip.add(
                            Component.translatable(
                                    "jei.crust_to_cosmos.ore_processor.additive_cost",
                                    String.format("%.1f%%", add.netAmountPerUnit() * 100.0))
                                    .withStyle(ChatFormatting.AQUA)));
        }

        // Default ingot mold catalyst icon
        ItemStack defaultMold = new ItemStack(
                BuiltInRegistries.ITEM.getOptional(FoundryMoldRegistry.DEFAULT_INGOT_MOLD_ID).orElse(Items.AIR));
        if (!defaultMold.isEmpty()) {
            builder.addSlot(RecipeIngredientRole.CATALYST, 46, 28)
                    .setBackground(slotDrawable, -1, -1)
                    .addItemStack(defaultMold)
                    .addRichTooltipCallback((view, tooltip) -> tooltip.add(
                            Component.translatable("jei.crust_to_cosmos.ore_processor.mold_hint")
                                    .withStyle(ChatFormatting.YELLOW)));
        }

        // Fluid inputs (up to 6 compact fluid slots)
        for (int i = 0; i < Math.min(6, recipe.fluidInputs().size()); i++) {
            FluidStack fs = recipe.fluidInputs().get(i);
            int fx = 6 + i * 16;
            builder.addSlot(RecipeIngredientRole.INPUT, fx, 66)
                    .addIngredient(NeoForgeTypes.FLUID_STACK, fs)
                    .setFluidRenderer(Math.max(1, fs.getAmount()), false, 14, 14);
        }

        // Primary outputs (items + cast ingot resolution for molten pools)
        FoundryMoldRegistry moldReg = getClientMoldRegistry();
        int outSlot = 0;
        for (CompiledOreRoute.ChancedItem ci : recipe.primaryOutputs()) {
            if (outSlot >= 4) break;
            int ox = 104 + (outSlot % 2) * 18;
            int oy = 8 + (outSlot / 2) * 18;
            ItemStack disp = ci.stack().copyWithCount(Math.max(1, (int) Math.floor(ci.expectedCount())));
            builder.addSlot(RecipeIngredientRole.OUTPUT, ox, oy)
                    .setBackground(slotDrawable, -1, -1)
                    .addItemStack(disp)
                    .addRichTooltipCallback((view, tooltip) -> tooltip.add(
                            Component.translatable("jei.crust_to_cosmos.ore_processor.expected_yield",
                                    String.format("%.2f", ci.expectedCount()))
                                    .withStyle(ChatFormatting.GREEN)));
            outSlot++;
        }
        for (CompiledOreRoute.MoltenOutput mo : recipe.moltenOutputs()) {
            FoundryMoldRegistry.CastResolution cast = moldReg != null ? moldReg.resolveCast(mo.fluid(), mo.amountMb(), ItemStack.EMPTY) : null;
            if (cast != null && outSlot < 4) {
                int ox = 104 + (outSlot % 2) * 18;
                int oy = 8 + (outSlot / 2) * 18;
                ItemStack ingotDisp = cast.output().copyWithCount(Math.max(1, (int) Math.floor(cast.expectedCount())));
                builder.addSlot(RecipeIngredientRole.OUTPUT, ox, oy)
                        .setBackground(slotDrawable, -1, -1)
                        .addItemStack(ingotDisp)
                        .addRichTooltipCallback((view, tooltip) -> {
                            tooltip.add(Component.translatable("jei.crust_to_cosmos.ore_processor.expected_yield",
                                    String.format("%.2f", cast.expectedCount())).withStyle(ChatFormatting.GREEN));
                            tooltip.add(Component.translatable("jei.crust_to_cosmos.ore_processor.molten_hint")
                                    .withStyle(ChatFormatting.GOLD));
                        });
                outSlot++;
            }
            if (outSlot < 4) {
                int ox = 104 + (outSlot % 2) * 18;
                int oy = 8 + (outSlot / 2) * 18;
                int mb = Math.max(1, (int) Math.round(mo.amountMb()));
                builder.addSlot(RecipeIngredientRole.OUTPUT, ox, oy)
                        .setBackground(slotDrawable, -1, -1)
                        .addIngredient(NeoForgeTypes.FLUID_STACK, new FluidStack(mo.fluid(), mb))
                        .setFluidRenderer(Math.max(144, mb), false, 16, 16)
                        .addRichTooltipCallback((view, tooltip) -> tooltip.add(
                                Component.translatable("jei.crust_to_cosmos.ore_processor.molten_hint")
                                        .withStyle(ChatFormatting.GOLD)));
                outSlot++;
            }
        }

        // Byproduct item outputs (up to 2 shown right side)
        for (int i = 0; i < Math.min(2, recipe.byproducts().size()); i++) {
            CompiledOreRoute.ChancedItem byp = recipe.byproducts().get(i);
            int bx = 148;
            int by = 8 + i * 18;
            builder.addSlot(RecipeIngredientRole.OUTPUT, bx, by)
                    .setBackground(slotDrawable, -1, -1)
                    .addItemStack(byp.stack().copyWithCount(1))
                    .addRichTooltipCallback((view, tooltip) -> tooltip.add(
                            Component.translatable("jei.crust_to_cosmos.ore_processor.byproduct_chance",
                                    String.format("%.1f%%", byp.expectedCount() * 100.0))
                                    .withStyle(ChatFormatting.GRAY)));
        }

        // Output fluids (up to 2)
        for (int i = 0; i < Math.min(2, recipe.fluidOutputs().size()); i++) {
            FluidStack fs = recipe.fluidOutputs().get(i);
            builder.addSlot(RecipeIngredientRole.OUTPUT, 134 + i * 18, 66)
                    .addIngredient(NeoForgeTypes.FLUID_STACK, fs)
                    .setFluidRenderer(Math.max(1, fs.getAmount()), false, 14, 14);
        }
    }

    private static List<ItemStack> collectGradeInputs(CompiledOreRoute recipe) {
        List<ItemStack> result = new ArrayList<>();
        if (recipe.category() == CompiledOreRoute.RouteCategory.OVERRIDE && !recipe.representativeInput().isEmpty()) {
            result.add(recipe.representativeInput().copy());
            return result;
        }
        String mineral = recipe.mineralId();
        for (String prefix : ORE_GRADE_PREFIXES) {
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath("immersivegeology", prefix + mineral);
            Item item = BuiltInRegistries.ITEM.getOptional(id).orElse(Items.AIR);
            if (item != Items.AIR) {
                result.add(new ItemStack(item));
            }
        }
        if (result.isEmpty() && !recipe.representativeInput().isEmpty()) {
            result.add(recipe.representativeInput().copy());
        }
        return result;
    }

    private static volatile FoundryMoldRegistry cachedClientRegistry;
    private static volatile int cachedGeneration = -1;

    private static FoundryMoldRegistry getClientMoldRegistry() {
        if (OreProcessorRecipeCache.getClientRoutes().isEmpty()) {
            cachedClientRegistry = null;
            cachedGeneration = -1;
            return null;
        }
        var level = Minecraft.getInstance().level;
        if (level == null) {
            cachedClientRegistry = null;
            cachedGeneration = -1;
            return null;
        }
        int gen = OreProcessorRecipeCache.getClientGeneration();
        FoundryMoldRegistry reg = cachedClientRegistry;
        if (reg == null || cachedGeneration != gen) {
            reg = FoundryMoldRegistry.build(level.getRecipeManager());
            cachedClientRegistry = reg;
            cachedGeneration = gen;
        }
        return reg;
    }

    @Override
    public void draw(
            CompiledOreRoute recipe,
            IRecipeSlotsView recipeSlotsView,
            GuiGraphics guiGraphics,
            double mouseX,
            double mouseY
    ) {
        var font = Minecraft.getInstance().font;
        guiGraphics.drawString(font, ">>>", 72, 24, 0xFF33B5E5, false);

        String cat = Component.translatable("gui.crust_to_cosmos.ore_processor.category." + recipe.category().getId()).getString();
        guiGraphics.drawString(font, cat, 68, 8, 0xFFFFB74D, false);

        String energy = LongEnergyBuffer.formatFe(recipe.baseEnergy()) + "FE";
        String sec = String.format("%.1fs", recipe.baseTimeTicks() / 20.0);
        guiGraphics.drawString(font, energy, 68, 46, 0xFFD0D4DC, false);
        guiGraphics.drawString(font, sec, 68, 56, 0xFF90A4AE, false);
    }
}
