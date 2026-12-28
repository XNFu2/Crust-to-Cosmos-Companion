package com.xnfu.crust_to_cosmos.feature.oreprocessor.menu;

import com.xnfu.crust_to_cosmos.client.multiblock.CtcMultiblockScreen;
import com.xnfu.crust_to_cosmos.core.network.ModNetwork;
import com.xnfu.crust_to_cosmos.core.network.OreProcessorActionPayload;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.compiler.CompiledOreRoute;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.compiler.OreProcessorRecipeCache;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.multiblock.OreProcessorState;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.fluids.FluidStack;

import java.util.ArrayList;
import java.util.List;

public class OreProcessorScreen extends CtcMultiblockScreen<OreProcessorMenu> {
    public static final ScreenRectangle FLOW = new ScreenRectangle(85, 40, 40, 15);
    private static final int IN_TANK_X0 = 52, IN_TANK_Y = 70, IN_TANK_W = 11, IN_TANK_H = 36, IN_TANK_GAP = 13;
    private static final int OUT_TANK_X0 = 185, OUT_TANK_Y = 27, OUT_TANK_W = 13, OUT_TANK_H = 36, OUT_TANK_GAP = 16;
    private static final int BTN_PREV_X = 133, BTN_PREV_Y = 125, BTN_NAV_W = 15, BTN_NAV_H = 14;
    private static final int BTN_LOCK_X = 149, BTN_LOCK_Y = 125, BTN_LOCK_W = 55, BTN_LOCK_H = 14;
    private static final int BTN_NEXT_X = 205, BTN_NEXT_Y = 125;
    private static final int BTN_EXP_X = 10, BTN_TOG_Y = 125, BTN_TOG_W = 38, BTN_TOG_H = 14;
    private static final int BTN_WASTE_X = 49, BTN_BYP_X = 88;

    public OreProcessorScreen(OreProcessorMenu menu, Inventory inv, Component title) {
        super(menu, inv, title, "ore_processor", 148, 70, 36);
    }

    @Override
    protected String slotLabel(int index) {
        if (index < OreProcessorState.SLOT_PRIMARY_IN_END) return "ore_processor.input";
        if (index < OreProcessorState.SLOT_ADDITIVE_END) return "ore_processor.additive";
        if (index == OreProcessorState.SLOT_MOLD) return "ore_processor.mold";
        return index < OreProcessorState.SLOT_PRIMARY_OUT_END ? "ore_processor.output" : "ore_processor.byproduct_slot";
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        panel(g, menu.energy, menu.energyCapacity);
        for (int i = 0; i < OreProcessorState.INPUT_TANK_COUNT; i++)
            tank(g, IN_TANK_X0 + i * IN_TANK_GAP, IN_TANK_Y, IN_TANK_W, IN_TANK_H,
                    menu.inputFluids.get(i), OreProcessorState.TANK_CAPACITY_MB);
        for (int i = 0; i < OreProcessorState.OUTPUT_TANK_COUNT; i++)
            tank(g, OUT_TANK_X0 + i * OUT_TANK_GAP, OUT_TANK_Y, OUT_TANK_W, OUT_TANK_H,
                    menu.outputFluids.get(i), OreProcessorState.TANK_CAPACITY_MB);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        heading(g, 198);
        flow(g, FLOW, menu.progress, menu.totalTicks, menu.parallel);
        status(g, "ore_processor.status." + menu.status.getKey(), 10, 110, 116);
        if (menu.activeRouteId != null) {
            String route = menu.activeRouteId.getPath().replace("auto/", "");
            drawFittedString(g, Component.literal(route), 133, 112, 87, INK, false);
        }

        button(g, BTN_PREV_X, BTN_PREV_Y, BTN_NAV_W, BTN_NAV_H, Component.literal("<"), STEEL);
        button(g, BTN_LOCK_X, BTN_LOCK_Y, BTN_LOCK_W, BTN_LOCK_H,
                Component.translatable(GUI + (menu.routeLocked ? "ore_processor.lock" : "ore_processor.auto")),
                menu.routeLocked ? WARNING : STEEL);
        button(g, BTN_NEXT_X, BTN_NEXT_Y, BTN_NAV_W, BTN_NAV_H, Component.literal(">"), STEEL);
        button(g, BTN_EXP_X, BTN_TOG_Y, BTN_TOG_W, BTN_TOG_H,
                Component.translatable(GUI + "ore_processor.export"), menu.autoExport ? ON : STEEL);
        button(g, BTN_WASTE_X, BTN_TOG_Y, BTN_TOG_W, BTN_TOG_H,
                Component.translatable(GUI + "ore_processor.waste"), menu.voidWasteFluids ? WARNING : STEEL);
        button(g, BTN_BYP_X, BTN_TOG_Y, BTN_TOG_W, BTN_TOG_H,
                Component.translatable(GUI + "ore_processor.byproduct"), menu.voidOverflowByproducts ? WARNING : STEEL);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);
        renderCustomTooltips(g, mouseX, mouseY);
    }

    private void renderCustomTooltips(GuiGraphics g, int mouseX, int mouseY) {
        int rx = mouseX - leftPos;
        int ry = mouseY - topPos;

        if (onEnergy(rx, ry)) {
            g.renderComponentTooltip(font, List.of(
                    Component.translatable("gui.crust_to_cosmos.ore_processor.energy",
                            String.format("%,d", menu.energy),
                            String.format("%,d", menu.energyCapacity))
                            .withStyle(ChatFormatting.GOLD)
            ), mouseX, mouseY);
            return;
        }

        for (int i = 0; i < OreProcessorState.INPUT_TANK_COUNT; i++) {
            int tx = IN_TANK_X0 + i * IN_TANK_GAP;
            if (inRect(rx, ry, tx, IN_TANK_Y, IN_TANK_W, IN_TANK_H)) {
                FluidStack fs = menu.inputFluids.get(i);
                List<Component> lines = new ArrayList<>();
                lines.add(fs.isEmpty()
                        ? Component.translatable("gui.crust_to_cosmos.ore_processor.tank_empty").withStyle(ChatFormatting.GRAY)
                        : fs.getHoverName().copy().withStyle(ChatFormatting.AQUA));
                lines.add(Component.literal(String.format("%,d / %,d mB", fs.getAmount(), OreProcessorState.TANK_CAPACITY_MB))
                        .withStyle(ChatFormatting.DARK_GRAY));
                if (!fs.isEmpty()) {
                    lines.add(Component.translatable("gui.crust_to_cosmos.ore_processor.tank_clear_hint")
                            .withStyle(ChatFormatting.YELLOW));
                }
                g.renderComponentTooltip(font, lines, mouseX, mouseY);
                return;
            }
        }

        for (int i = 0; i < OreProcessorState.OUTPUT_TANK_COUNT; i++) {
            int tx = OUT_TANK_X0 + i * OUT_TANK_GAP;
            if (inRect(rx, ry, tx, OUT_TANK_Y, OUT_TANK_W, OUT_TANK_H)) {
                FluidStack fs = menu.outputFluids.get(i);
                Component label = Component.translatable(i == 0
                        ? "gui.crust_to_cosmos.ore_processor.out_tank_byproduct"
                        : "gui.crust_to_cosmos.ore_processor.out_tank_gas").withStyle(ChatFormatting.GOLD);
                g.renderComponentTooltip(font, List.of(
                        label,
                        fs.isEmpty()
                                ? Component.translatable("gui.crust_to_cosmos.ore_processor.tank_empty").withStyle(ChatFormatting.GRAY)
                                : fs.getHoverName().copy().withStyle(ChatFormatting.AQUA),
                        Component.literal(String.format("%,d / %,d mB", fs.getAmount(), OreProcessorState.TANK_CAPACITY_MB))
                                .withStyle(ChatFormatting.DARK_GRAY)
                ), mouseX, mouseY);
                return;
            }
        }

        if (inRect(rx, ry, BTN_LOCK_X, BTN_LOCK_Y, BTN_LOCK_W, BTN_LOCK_H)
                || (menu.activeRouteId != null && inRect(rx, ry, 133, 110, 87, 12))) {
            List<Component> lines = new ArrayList<>();
            lines.add(Component.translatable(menu.routeLocked
                    ? "gui.crust_to_cosmos.ore_processor.route_locked"
                    : "gui.crust_to_cosmos.ore_processor.route_auto").withStyle(ChatFormatting.GOLD));
            CompiledOreRoute route = OreProcessorRecipeCache.getClientRouteById(
                    menu.routeLocked ? menu.lockedRouteId : menu.activeRouteId);
            if (route != null) {
                lines.add(Component.literal(route.routeId().toString()).withStyle(ChatFormatting.GRAY));
                lines.add(Component.literal(String.join(" → ", route.stepTrace())).withStyle(ChatFormatting.DARK_AQUA));
            }
            g.renderComponentTooltip(font, lines, mouseX, mouseY);
            return;
        }

        if (inRect(rx, ry, BTN_EXP_X, BTN_TOG_Y, BTN_TOG_W, BTN_TOG_H)) {
            g.renderTooltip(font, Component.translatable("gui.crust_to_cosmos.ore_processor.toggle_auto_export",
                    onOff(menu.autoExport)), mouseX, mouseY);
        } else if (inRect(rx, ry, BTN_WASTE_X, BTN_TOG_Y, BTN_TOG_W, BTN_TOG_H)) {
            g.renderTooltip(font, Component.translatable("gui.crust_to_cosmos.ore_processor.toggle_void_waste",
                    onOff(menu.voidWasteFluids)), mouseX, mouseY);
        } else if (inRect(rx, ry, BTN_BYP_X, BTN_TOG_Y, BTN_TOG_W, BTN_TOG_H)) {
            g.renderTooltip(font, Component.translatable("gui.crust_to_cosmos.ore_processor.toggle_void_byproduct",
                    onOff(menu.voidOverflowByproducts)), mouseX, mouseY);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int rx = (int) mouseX - leftPos;
        int ry = (int) mouseY - topPos;

        if (button == 0) {
            if (inRect(rx, ry, BTN_PREV_X, BTN_PREV_Y, BTN_NAV_W, BTN_NAV_H)) {
                sendAction(OreProcessorActionPayload.Action.CYCLE_ROUTE_PREV, 0);
                return true;
            }
            if (inRect(rx, ry, BTN_NEXT_X, BTN_NEXT_Y, BTN_NAV_W, BTN_NAV_H)) {
                sendAction(OreProcessorActionPayload.Action.CYCLE_ROUTE_NEXT, 0);
                return true;
            }
            if (inRect(rx, ry, BTN_LOCK_X, BTN_LOCK_Y, BTN_LOCK_W, BTN_LOCK_H)) {
                sendAction(OreProcessorActionPayload.Action.TOGGLE_LOCK_ROUTE, 0);
                return true;
            }
            if (inRect(rx, ry, BTN_EXP_X, BTN_TOG_Y, BTN_TOG_W, BTN_TOG_H)) {
                sendAction(OreProcessorActionPayload.Action.TOGGLE_AUTO_EXPORT, 0);
                return true;
            }
            if (inRect(rx, ry, BTN_WASTE_X, BTN_TOG_Y, BTN_TOG_W, BTN_TOG_H)) {
                sendAction(OreProcessorActionPayload.Action.TOGGLE_VOID_WASTE_FLUID, 0);
                return true;
            }
            if (inRect(rx, ry, BTN_BYP_X, BTN_TOG_Y, BTN_TOG_W, BTN_TOG_H)) {
                sendAction(OreProcessorActionPayload.Action.TOGGLE_VOID_OVERFLOW_ITEM, 0);
                return true;
            }
            if (Screen.hasShiftDown()) {
                for (int i = 0; i < OreProcessorState.INPUT_TANK_COUNT; i++) {
                    int tx = IN_TANK_X0 + i * IN_TANK_GAP;
                    if (inRect(rx, ry, tx, IN_TANK_Y, IN_TANK_W, IN_TANK_H) && !menu.inputFluids.get(i).isEmpty()) {
                        sendAction(OreProcessorActionPayload.Action.CLEAR_INPUT_TANK, i);
                        return true;
                    }
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private void sendAction(OreProcessorActionPayload.Action action, int index) {
        ModNetwork.sendOreProcessorAction(new OreProcessorActionPayload(menu.masterPos, action, index));
    }

    private static Component onOff(boolean v) {
        return Component.translatable(v ? "options.on" : "options.off");
    }
}
