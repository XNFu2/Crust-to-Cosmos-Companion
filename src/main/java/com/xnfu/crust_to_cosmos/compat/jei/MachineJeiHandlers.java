package com.xnfu.crust_to_cosmos.compat.jei;

import blusunrize.immersiveengineering.common.util.compat.jei.JEIRecipeTypes;
import com.xnfu.crust_to_cosmos.client.advanced.AdvancedScreen;
import com.xnfu.crust_to_cosmos.client.multiblock.CtcMultiblockScreen;
import com.xnfu.crust_to_cosmos.feature.advanced.AdvancedMachine;
import com.xnfu.crust_to_cosmos.feature.ieext.assembler.PrecisionAssemblerScreen;
import com.xnfu.crust_to_cosmos.feature.ieext.capacitor.HvCapacitorScreen;
import com.xnfu.crust_to_cosmos.feature.ieext.common.IeExtRegistration;
import com.xnfu.crust_to_cosmos.feature.ieext.press.HeavyPressScreen;
import com.xnfu.crust_to_cosmos.feature.ieext.processor.ProcessorMode;
import com.xnfu.crust_to_cosmos.feature.ieext.processor.UniversalProcessorScreen;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.menu.OreProcessorScreen;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.handlers.IGuiClickableArea;
import mezz.jei.api.gui.handlers.IGuiContainerHandler;
import mezz.jei.api.recipe.IFocusFactory;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import mezz.jei.api.runtime.IRecipesGui;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.EnumMap;
import java.util.List;

final class MachineJeiHandlers {
    private MachineJeiHandlers() {}

    static void registerOreProcessor(IGuiHandlerRegistration registration) {
        addArea(registration, OreProcessorScreen.class, new RecipeArea(OreProcessorScreen.FLOW, OreProcessorJeiCategory.RECIPE_TYPE));
    }

    static void registerIeExt(IGuiHandlerRegistration registration) {
        addArea(registration, HeavyPressScreen.class, new RecipeArea(HeavyPressScreen.FLOW, JEIRecipeTypes.METAL_PRESS));
        addArea(registration, PrecisionAssemblerScreen.class, new RecipeArea(PrecisionAssemblerScreen.FLOW,
                PrecisionAssemblyJeiCategory.RECIPE_TYPE, JEIRecipeTypes.BLUEPRINT));

        var flow = UniversalProcessorScreen.FLOW;
        var byMode = new EnumMap<ProcessorMode, List<IGuiClickableArea>>(ProcessorMode.class);
        for (ProcessorMode mode : ProcessorMode.values()) {
            byMode.put(mode, List.of(new RecipeArea(flow, processorTypes(mode))));
        }
        registration.addGuiContainerHandler(UniversalProcessorScreen.class, new IGuiContainerHandler<UniversalProcessorScreen>() {
            @Override
            public List<IGuiClickableArea> getGuiClickableAreas(UniversalProcessorScreen screen, double x, double y) {
                return byMode.get(screen.getMenu().mode);
            }
        });

        // A capacitor has no processing recipes. JEI Multiblocks indexes the formed block as its output.
        var structures = ResourceLocation.fromNamespaceAndPath("jeimultiblocks", "multiblock");
        if (registration.getJeiHelpers().getRecipeType(structures).isPresent()) {
            addArea(registration, HvCapacitorScreen.class, new CapacitorStructureArea());
        }
    }

    static void registerAdvanced(IGuiHandlerRegistration registration) {
        var byMachine = new EnumMap<AdvancedMachine, List<IGuiClickableArea>>(AdvancedMachine.class);
        for (AdvancedMachine machine : AdvancedMachine.values()) {
            byMachine.put(machine, List.of(new RecipeArea(AdvancedScreen.FLOW, AdvancedMachineJeiCategory.typeFor(machine))));
        }
        registration.addGuiContainerHandler(AdvancedScreen.class, new IGuiContainerHandler<AdvancedScreen>() {
            @Override
            public List<IGuiClickableArea> getGuiClickableAreas(AdvancedScreen screen, double x, double y) {
                return byMachine.get(screen.getMenu().machine);
            }
        });

    }

    private static <T extends CtcMultiblockScreen<?>> void addArea(IGuiHandlerRegistration registration,
            Class<T> screen, IGuiClickableArea area) {
        registration.addGuiContainerHandler(screen, new IGuiContainerHandler<T>() {
            private final List<IGuiClickableArea> areas = List.of(area);

            @Override
            public List<IGuiClickableArea> getGuiClickableAreas(T screen, double x, double y) {
                return areas;
            }
        });
    }

    private record RecipeArea(Rect2i area, List<RecipeType<?>> types) implements IGuiClickableArea {
        RecipeArea(ScreenRectangle flow, RecipeType<?>... types) {
            this(new Rect2i(flow.left(), flow.top(), flow.width(), flow.height()), List.of(types));
        }

        @Override
        public Rect2i getArea() {
            return area;
        }

        @Override
        public void onClick(IFocusFactory focusFactory, IRecipesGui recipesGui) {
            recipesGui.showTypes(types);
            // JEI sorts by its global category order. Prefer this machine's native
            // recipes, keeping blueprints or potions available as secondary tabs.
            if (types.size() > 1) recipesGui.setRecipeCategory(types.getFirst());
        }
    }

    static RecipeType<?>[] processorTypes(ProcessorMode mode) {
        return switch (mode) {
            case SQUEEZER -> new RecipeType<?>[]{JEIRecipeTypes.SQUEEZER};
            case FERMENTER -> new RecipeType<?>[]{JEIRecipeTypes.FERMENTER};
            case REFINERY -> new RecipeType<?>[]{JEIRecipeTypes.REFINERY};
            // IE's synthetic bucket-filling examples bypass the recipe list used by ModeRecipeAdapter.
            case BOTTLING -> new RecipeType<?>[]{JEIRecipeTypes.BOTTLING_MACHINE, JEIRecipeTypes.BOTTLING_MACHINE_POTIONS};
            case MIXER -> new RecipeType<?>[]{JEIRecipeTypes.MIXER, JEIRecipeTypes.MIXER_POTIONS};
        };
    }

    private static final class CapacitorStructureArea implements IGuiClickableArea {
        private final Rect2i area;

        private CapacitorStructureArea() {
            var title = HvCapacitorScreen.TITLE_AREA;
            area = new Rect2i(title.left(), title.top(), title.width(), title.height());
        }

        @Override
        public Rect2i getArea() {
            return area;
        }

        @Override
        public void getTooltip(ITooltipBuilder tooltip) {
            tooltip.add(Component.translatable("jei.crust_to_cosmos.show_structure"));
        }

        @Override
        public void onClick(IFocusFactory focusFactory, IRecipesGui recipesGui) {
            recipesGui.show(focusFactory.createFocus(RecipeIngredientRole.OUTPUT, VanillaTypes.ITEM_STACK,
                    IeExtRegistration.HV_CAPACITOR.iconStack()));
        }
    }
}
