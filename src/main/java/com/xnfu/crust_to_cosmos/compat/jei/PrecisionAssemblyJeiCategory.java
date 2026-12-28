package com.xnfu.crust_to_cosmos.compat.jei;

import blusunrize.immersiveengineering.api.crafting.IngredientWithSize;
import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import com.xnfu.crust_to_cosmos.feature.ieext.assembler.PrecisionAssemblyRecipe;
import com.xnfu.crust_to_cosmos.feature.ieext.common.IeExtRegistration;
import com.xnfu.crust_to_cosmos.feature.multiblock.LongEnergyBuffer;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.neoforged.neoforge.fluids.FluidStack;

/**
 * JEI category for {@code crust_to_cosmos:precision_assembly} liquid-solid recipes.
 */
public class PrecisionAssemblyJeiCategory implements IRecipeCategory<RecipeHolder<PrecisionAssemblyRecipe>> {
    @SuppressWarnings("unchecked")
    public static final RecipeType<RecipeHolder<PrecisionAssemblyRecipe>> RECIPE_TYPE =
            new RecipeType<>(
                    ResourceLocation.fromNamespaceAndPath(CrustToCosmosCompanion.MODID, "precision_assembly"),
                    (Class<RecipeHolder<PrecisionAssemblyRecipe>>) (Class<?>) RecipeHolder.class
            );

    private static final int W = 166;
    private static final int H = 74;

    private final IDrawable icon;
    private final IDrawable slotDrawable;

    public PrecisionAssemblyJeiCategory(IGuiHelper guiHelper) {
        this.icon = guiHelper.createDrawableItemStack(new ItemStack(IeExtRegistration.PRECISION_ASSEMBLER.blockItem().get()));
        this.slotDrawable = guiHelper.getSlotDrawable();
    }

    @Override
    public RecipeType<RecipeHolder<PrecisionAssemblyRecipe>> getRecipeType() {
        return RECIPE_TYPE;
    }

    @Override
    public Component getTitle() {
        return Component.translatable("jei.crust_to_cosmos.precision_assembly");
    }

    @Override
    public int getWidth() {
        return W;
    }

    @Override
    public int getHeight() {
        return H;
    }

    @Override
    public IDrawable getIcon() {
        return icon;
    }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, RecipeHolder<PrecisionAssemblyRecipe> holder, IFocusGroup focuses) {
        PrecisionAssemblyRecipe r = holder.value();
        int idx = 0;
        for (IngredientWithSize ing : r.inputs()) {
            if (idx >= 6) break;
            int col = idx % 3;
            int row = idx / 3;
            builder.addSlot(RecipeIngredientRole.INPUT, 6 + col * 18, 10 + row * 18)
                    .setBackground(slotDrawable, -1, -1)
                    .addItemStacks(ing.getMatchingStackList());
            idx++;
        }
        if (r.fluidInput().isPresent()) {
            var fi = r.fluidInput().get();
            FluidStack[] fluids = fi.getFluids();
            if (fluids.length > 0) {
                var fSlot = builder.addSlot(RecipeIngredientRole.INPUT, 66, 10)
                        .setFluidRenderer(Math.max(100, fi.amount()), false, 14, 34);
                for (FluidStack f : fluids) {
                    fSlot.addFluidStack(f.getFluid(), f.getAmount());
                }
            }
        }
        for (int i = 0; i < Math.min(2, r.outputs().size()); i++) {
            builder.addSlot(RecipeIngredientRole.OUTPUT, 122 + i * 18, 19)
                    .setBackground(slotDrawable, -1, -1)
                    .addItemStack(r.outputs().get(i));
        }
    }

    @Override
    public void draw(RecipeHolder<PrecisionAssemblyRecipe> holder, IRecipeSlotsView view, GuiGraphics g, double mouseX, double mouseY) {
        g.fill(0, 0, W, H, 0xFF2B2F36);
        g.fill(1, 1, W - 1, H - 1, 0xFF383E47);
        // Progress arrow
        g.fill(88, 24, 114, 30, 0xFF1D2024);
        g.fill(89, 25, 113, 29, 0xFF42C5E8);

        PrecisionAssemblyRecipe r = holder.value();
        var font = Minecraft.getInstance().font;
        if (r.blueprintCategory() != null && !r.blueprintCategory().isEmpty()) {
            g.drawString(font, "BP: " + r.blueprintCategory(), 6, 50, 0xFF8FB8E8, false);
        }
        String meta = LongEnergyBuffer.formatFe(r.energy()) + " FE  |  " + String.format("%.1fs", r.time() / 20.0);
        g.drawCenteredString(font, meta, W / 2, 62, 0xFFD9C58F);
    }
}
