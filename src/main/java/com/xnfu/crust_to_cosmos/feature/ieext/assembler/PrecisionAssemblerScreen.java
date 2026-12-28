package com.xnfu.crust_to_cosmos.feature.ieext.assembler;

import com.xnfu.crust_to_cosmos.client.multiblock.CtcMultiblockScreen;
import com.xnfu.crust_to_cosmos.core.network.IeExtActionPayload;
import com.xnfu.crust_to_cosmos.core.network.ModNetwork;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;

import java.util.List;

public class PrecisionAssemblerScreen extends CtcMultiblockScreen<PrecisionAssemblerMenu> {
    public static final ScreenRectangle FLOW = new ScreenRectangle(114, 72, 34, 15);
    private static final int TANK_X = 91, TANK_Y = 52, TANK_W = 14, TANK_H = 54;
    private static final int PREV_X = 119, NAV_Y = 106, NAV_W = 15, NAV_H = 15;
    private static final int LOCK_X = 135, LOCK_W = 49, NEXT_X = 185;

    public PrecisionAssemblerScreen(PrecisionAssemblerMenu menu, Inventory inv, Component title) {
        super(menu, inv, title, "precision_assembler", 130, 27, 91);
    }

    @Override
    protected String slotLabel(int index) {
        if (index < PrecisionAssemblerState.SLOT_BP_END) return "assembler.plans";
        return index < PrecisionAssemblerState.SLOT_IN_END ? "common.input" : "common.output";
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        panel(g, menu.energy, menu.energyCapacity);
        tank(g, TANK_X, TANK_Y, TANK_W, TANK_H, menu.inputFluid, PrecisionAssemblerState.TANK_CAPACITY);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        exportButton(g, menu.autoExport);
        flow(g, FLOW, menu.progress, menu.totalTicks, menu.parallel);
        status(g, "assembler.status." + menu.status.getKey(), 10, 108, 100);
        drawFittedString(g, Component.translatable(GUI + "assembler.plans"), 160, 31, 42, INK, false);
        button(g, PREV_X, NAV_Y, NAV_W, NAV_H, Component.literal("<"), STEEL);
        button(g, LOCK_X, NAV_Y, LOCK_W, NAV_H,
                Component.translatable(GUI + (menu.recipeLocked ? "assembler.locked" : "assembler.auto")),
                menu.recipeLocked ? WARNING : STEEL);
        button(g, NEXT_X, NAV_Y, NAV_W, NAV_H, Component.literal(">"), STEEL);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);

        int mx = mouseX - leftPos;
        int my = mouseY - topPos;
        if (onEnergy(mx, my)) {
            g.renderTooltip(font, storedEnergy(menu.energy, menu.energyCapacity), mouseX, mouseY);
        } else if (inRect(mx, my, TANK_X, TANK_Y, TANK_W, TANK_H)) {
            if (menu.inputFluid.isEmpty()) {
                g.renderTooltip(font, Component.translatable("gui.crust_to_cosmos.common.empty_tank"), mouseX, mouseY);
            } else {
                g.renderComponentTooltip(font, List.of(
                        menu.inputFluid.getHoverName().copy().withStyle(ChatFormatting.AQUA),
                        Component.literal(String.format("%,d / %,d mB", menu.inputFluid.getAmount(), PrecisionAssemblerState.TANK_CAPACITY)).withStyle(ChatFormatting.GRAY),
                        Component.translatable("gui.crust_to_cosmos.common.shift_click_clear").withStyle(ChatFormatting.DARK_GRAY)
                ), mouseX, mouseY);
            }
        } else if (inRect(mx, my, LOCK_X, NAV_Y, LOCK_W, NAV_H)) {
            ResourceLocation shown = menu.recipeLocked ? menu.lockedRecipeId : menu.activeRecipeId;
            g.renderTooltip(font, Component.literal(shown != null ? shown.getPath() : "--"), mouseX, mouseY);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        double mx = mouseX - leftPos;
        double my = mouseY - topPos;
        if (inRect(mx, my, PREV_X, NAV_Y, NAV_W, NAV_H)) {
            ModNetwork.sendIeExtAction(new IeExtActionPayload(IeExtActionPayload.KIND_ASSEMBLER, menu.masterPos, PrecisionAssemblerMenu.ACTION_CYCLE_PREV, 0));
            return true;
        }
        if (inRect(mx, my, LOCK_X, NAV_Y, LOCK_W, NAV_H)) {
            ModNetwork.sendIeExtAction(new IeExtActionPayload(IeExtActionPayload.KIND_ASSEMBLER, menu.masterPos, PrecisionAssemblerMenu.ACTION_TOGGLE_LOCK, 0));
            return true;
        }
        if (inRect(mx, my, NEXT_X, NAV_Y, NAV_W, NAV_H)) {
            ModNetwork.sendIeExtAction(new IeExtActionPayload(IeExtActionPayload.KIND_ASSEMBLER, menu.masterPos, PrecisionAssemblerMenu.ACTION_CYCLE_NEXT, 0));
            return true;
        }
        if (onExport(mx, my)) {
            ModNetwork.sendIeExtAction(new IeExtActionPayload(IeExtActionPayload.KIND_ASSEMBLER, menu.masterPos, PrecisionAssemblerMenu.ACTION_TOGGLE_AUTO_EXPORT, 0));
            return true;
        }
        if (Screen.hasShiftDown() && inRect(mx, my, TANK_X, TANK_Y, TANK_W, TANK_H)) {
            ModNetwork.sendIeExtAction(new IeExtActionPayload(IeExtActionPayload.KIND_ASSEMBLER, menu.masterPos, PrecisionAssemblerMenu.ACTION_CLEAR_TANK, 0));
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }
}
