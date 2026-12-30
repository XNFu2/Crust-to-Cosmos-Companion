package com.xnfu.crust_to_cosmos.compat.jei;

import com.xnfu.crust_to_cosmos.feature.advanced.AdvancedMachine;
import com.xnfu.crust_to_cosmos.feature.advanced.AdvancedRecipe;
import com.xnfu.crust_to_cosmos.feature.advanced.AdvancedState;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.neoforge.NeoForgeTypes;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;

import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.List;

/** Both machines share the layout, but each has its own recipe index and catalysts. */
final class AdvancedMachineJeiCategory implements IRecipeCategory<RecipeHolder<AdvancedRecipe>> {
    private static final EnumMap<AdvancedMachine, RecipeType<RecipeHolder<AdvancedRecipe>>> TYPES =
            new EnumMap<>(AdvancedMachine.class);
    static {
        for (AdvancedMachine machine : AdvancedMachine.values()) {
            TYPES.put(machine, RecipeType.createRecipeHolderType(machine.id));
        }
    }

    private static final int WIDTH = 170;
    private static final int HEIGHT = 86;
    private final AdvancedMachine machine;
    private final IDrawable icon;
    private final IDrawable arrow;

    AdvancedMachineJeiCategory(AdvancedMachine machine, IGuiHelper gui) {
        this.machine = machine;
        this.icon = gui.createDrawableItemStack(new ItemStack(machine.item()));
        this.arrow = gui.getRecipeArrowFilled();
    }

    static RecipeType<RecipeHolder<AdvancedRecipe>> typeFor(AdvancedMachine machine) {
        return TYPES.get(machine);
    }

    @Override public RecipeType<RecipeHolder<AdvancedRecipe>> getRecipeType() { return typeFor(machine); }
    @Override public Component getTitle() { return machine.title(); }
    @Override public IDrawable getIcon() { return icon; }
    @Override public int getWidth() { return WIDTH; }
    @Override public int getHeight() { return HEIGHT; }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, RecipeHolder<AdvancedRecipe> holder, IFocusGroup focuses) {
        AdvancedRecipe recipe = holder.value();
        int inputX = recipe.fluidInput().isPresent() ? 8 : 18;
        for (int i = 0; i < recipe.inputs().size(); i++) {
            builder.addInputSlot(inputX + i % 2 * 18, rowY(i, recipe.inputs().size()))
                    .setStandardSlotBackground()
                    .addItemStacks(List.of(recipe.inputs().get(i).getItems()));
        }
        recipe.fluidInput().ifPresent(fluid -> builder.addInputSlot(49, 27)
                .setStandardSlotBackground()
                .setFluidRenderer(fluid.amount(), false, 16, 16)
                .addIngredients(NeoForgeTypes.FLUID_STACK, List.of(fluid.getFluids())));
        for (int i = 0; i < recipe.outputs().size(); i++) {
            builder.addOutputSlot(128 + i % 2 * 18, rowY(i, recipe.outputs().size()))
                    .setStandardSlotBackground()
                    .addItemStack(recipe.outputs().get(i));
        }
    }

    private static int rowY(int index, int size) {
        return size <= 2 ? 27 : 18 + index / 2 * 18;
    }

    @Override
    public void draw(RecipeHolder<AdvancedRecipe> holder, IRecipeSlotsView slots, GuiGraphics g, double x, double y) {
        AdvancedRecipe recipe = holder.value();
        var font = Minecraft.getInstance().font;
        g.fill(0, 0, WIDTH, HEIGHT, 0xFF2B2F36);
        g.fill(1, 15, WIDTH - 1, 56, 0xFF383E47);
        String mode = switch (machine) {
            case SEPARATOR -> recipe.secondary() ? "secondary" : "primary";
            case TOWER -> "refining";
        };
        g.drawCenteredString(font, Component.translatable("gui.crust_to_cosmos.advanced." + mode),
                WIDTH / 2, 4, recipe.secondary() ? 0xFFFFBF67 : machine == AdvancedMachine.TOWER ? 0xFFFF99D8 : 0xFF8ADCEC);

        if (recipe.fluidInput().isPresent()) {
            arrow.draw(g, 96 - arrow.getWidth() / 2, 28 - arrow.getHeight() / 2);
            g.drawCenteredString(font, recipe.fluidInput().get().amount() + " mB", 96, 40, 0xFF8ADCEC);
        } else {
            arrow.draw(g, WIDTH / 2 - arrow.getWidth() / 2, 35 - arrow.getHeight() / 2);
        }

        // Display one operation, before the controller scales energy for parallel jobs.
        String seconds = BigDecimal.valueOf(recipe.time() * 5L, 2).stripTrailingZeros().toPlainString() + " s";
        g.drawString(font, recipe.energy() + " FE", 6, 60, 0xFFD9C58F, false);
        g.drawString(font, seconds, WIDTH - 6 - font.width(seconds), 60, 0xFFD0D4DC, false);
        long peak = Math.ceilDiv((long) recipe.energy(), recipe.time());
        long cap = Math.min(AdvancedState.PARALLEL_LIMIT, (long) recipe.time() * AdvancedState.POWER_LIMIT / recipe.energy());
        g.drawString(font, peak + " FE/t", 6, 73, 0xFFE7E9F1, false);
        var parallel = Component.translatable("gui.crust_to_cosmos.advanced.base_parallel", cap);
        g.drawString(font, parallel, WIDTH - 6 - font.width(parallel), 73, 0xFF8ADCEC, false);
    }
}
