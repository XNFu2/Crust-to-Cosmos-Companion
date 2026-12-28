package com.xnfu.crust_to_cosmos.compat.jei;

import com.xnfu.crust_to_cosmos.client.advanced.AssemblyGuide;
import com.xnfu.crust_to_cosmos.feature.advanced.AdvancedMachine;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.EnumMap;
import java.util.List;

/** Index the six real components; opening the layer view doesn't require owning a controller. */
final class AssemblyJeiCategory implements IRecipeCategory<AdvancedMachine> {
    static final RecipeType<AdvancedMachine> TYPE = RecipeType.create("crust_to_cosmos", "assembly_guide", AdvancedMachine.class);
    private final EnumMap<AdvancedMachine, List<AssemblyGuide.Material>> materials = new EnumMap<>(AdvancedMachine.class);
    private final IDrawable icon;

    AssemblyJeiCategory(IGuiHelper gui) {
        icon = gui.createDrawableItemStack(new ItemStack(AdvancedMachine.SEPARATOR.controller()));
        for (var machine : AdvancedMachine.values()) materials.put(machine, AssemblyGuide.materials(machine));
    }

    @Override public RecipeType<AdvancedMachine> getRecipeType() { return TYPE; }
    @Override public Component getTitle() { return Component.translatable("gui.crust_to_cosmos.advanced.assembly"); }
    @Override public IDrawable getIcon() { return icon; }
    @Override public int getWidth() { return 170; }
    @Override public int getHeight() { return 88; }

    @Override
    public void setRecipe(IRecipeLayoutBuilder builder, AdvancedMachine machine, IFocusGroup focuses) {
        var list = materials.get(machine);
        for (int i = 0; i < list.size(); i++) {
            builder.addInputSlot(7 + i % 3 * 55, 20 + i / 3 * 21).setStandardSlotBackground()
                    .addItemStack(list.get(i).stack());
        }
        builder.addOutputSlot(145, 65).setStandardSlotBackground().addItemStack(new ItemStack(machine.item()));
    }

    @Override
    public void createRecipeExtras(IRecipeExtrasBuilder builder, AdvancedMachine machine, IFocusGroup focuses) {
        builder.addButton(129, 18, () -> {
            var mc = Minecraft.getInstance();
            mc.setScreen(new AssemblyGuide(machine, mc.screen));
        }).setPosition(6, 64).setMessage(getTitle());
    }

    @Override
    public void draw(AdvancedMachine machine, IRecipeSlotsView slots, GuiGraphics g, double x, double y) {
        var font = Minecraft.getInstance().font;
        g.fill(0, 0, getWidth(), getHeight(), 0xFF202832);
        g.drawCenteredString(font, machine.title(), 85, 5,
                machine == AdvancedMachine.TOWER ? 0xFFFF9ADB : 0xFF65F8F1);
        var list = materials.get(machine);
        for (int i = 0; i < list.size(); i++) {
            g.drawString(font, "x" + list.get(i).total(), 27 + i % 3 * 55, 24 + i / 3 * 21, 0xFFEBF1F5, false);
        }
    }
}
