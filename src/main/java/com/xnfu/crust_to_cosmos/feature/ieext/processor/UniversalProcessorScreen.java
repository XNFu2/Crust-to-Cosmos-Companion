package com.xnfu.crust_to_cosmos.feature.ieext.processor;

import com.xnfu.crust_to_cosmos.client.multiblock.CtcMultiblockScreen;
import com.xnfu.crust_to_cosmos.core.network.IeExtActionPayload;
import com.xnfu.crust_to_cosmos.core.network.ModNetwork;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.fluids.FluidStack;

import java.util.List;

public class UniversalProcessorScreen extends CtcMultiblockScreen<UniversalProcessorMenu> {
    public static final ScreenRectangle FLOW = new ScreenRectangle(109, 65, 32, 15);
    private static final int MODE_BTN_X0 = 10, MODE_BTN_Y = 25, MODE_BTN_W = 40, MODE_BTN_H = 16, MODE_BTN_GAP = 2;
    private static final int IN_T0_X = 70, IN_T1_X = 88, OUT_T_X = 187, TANK_Y = 48, TANK_W = 14, TANK_H = 50;

    public UniversalProcessorScreen(UniversalProcessorMenu menu, Inventory inv, Component title) {
        super(menu, inv, title, "universal_processor", 120, 48, 61);
    }

    @Override
    protected String slotLabel(int index) {
        return index < UniversalProcessorState.SLOT_IN_END ? "common.input" : "common.output";
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        panel(g, menu.energy, menu.energyCapacity);
        tank(g, IN_T0_X, TANK_Y, TANK_W, TANK_H, menu.inFluid0, UniversalProcessorState.TANK_CAPACITY);
        tank(g, IN_T1_X, TANK_Y, TANK_W, TANK_H, menu.inFluid1, UniversalProcessorState.TANK_CAPACITY);
        tank(g, OUT_T_X, TANK_Y, TANK_W, TANK_H, menu.outFluid, UniversalProcessorState.TANK_CAPACITY);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        exportButton(g, menu.autoExport);
        status(g, "processor.status." + menu.status.getKey(), 10, 101, 191);
        flow(g, FLOW, menu.progress, menu.totalTicks, menu.parallel);
        for (ProcessorMode m : ProcessorMode.values()) {
            int bx = MODE_BTN_X0 + m.ordinal() * (MODE_BTN_W + MODE_BTN_GAP);
            int tint = m == menu.mode ? ON : m.isEnabled() && menu.isEmptyForSwitch ? STEEL : 0xFF383638;
            button(g, bx, MODE_BTN_Y, MODE_BTN_W, MODE_BTN_H,
                    Component.translatable(GUI + "processor.mode_short." + m.getKey()), tint);
            if (m == menu.mode)
                g.fill(bx + 2, MODE_BTN_Y + 1, bx + MODE_BTN_W - 2, MODE_BTN_Y + 3, 0xFF000000 | m.getColorRgb());
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);

        int mx = mouseX - leftPos;
        int my = mouseY - topPos;
        if (onEnergy(mx, my)) {
            g.renderTooltip(font, storedEnergy(menu.energy, menu.energyCapacity), mouseX, mouseY);
        } else if (inRect(mx, my, IN_T0_X, TANK_Y, TANK_W, TANK_H)) {
            renderTankTooltip(g, menu.inFluid0, mouseX, mouseY);
        } else if (inRect(mx, my, IN_T1_X, TANK_Y, TANK_W, TANK_H)) {
            renderTankTooltip(g, menu.inFluid1, mouseX, mouseY);
        } else if (inRect(mx, my, OUT_T_X, TANK_Y, TANK_W, TANK_H)) {
            renderTankTooltip(g, menu.outFluid, mouseX, mouseY);
        } else {
            ProcessorMode[] modes = ProcessorMode.values();
            for (int i = 0; i < modes.length; i++) {
                int bx = MODE_BTN_X0 + i * (MODE_BTN_W + MODE_BTN_GAP);
                if (inRect(mx, my, bx, MODE_BTN_Y, MODE_BTN_W, MODE_BTN_H)) {
                    ProcessorMode m = modes[i];
                    g.renderComponentTooltip(font, List.of(
                            Component.translatable("gui.crust_to_cosmos.processor.mode." + m.getKey()).withStyle(ChatFormatting.WHITE),
                            !m.isEnabled() ? Component.translatable(GUI + "processor.disabled").withStyle(ChatFormatting.RED)
                                    : menu.isEmptyForSwitch || m == menu.mode
                                    ? Component.translatable("gui.crust_to_cosmos.processor.switch_ready").withStyle(ChatFormatting.GREEN)
                                    : Component.translatable("msg.crust_to_cosmos.processor_must_be_empty").withStyle(ChatFormatting.RED)
                    ), mouseX, mouseY);
                    break;
                }
            }
        }
    }

    private void renderTankTooltip(GuiGraphics g, FluidStack fs, int mouseX, int mouseY) {
        if (fs.isEmpty()) {
            g.renderTooltip(font, Component.translatable("gui.crust_to_cosmos.common.empty_tank"), mouseX, mouseY);
        } else {
            g.renderComponentTooltip(font, List.of(
                    fs.getHoverName().copy().withStyle(ChatFormatting.AQUA),
                    Component.literal(String.format("%,d / %,d mB", fs.getAmount(), UniversalProcessorState.TANK_CAPACITY)).withStyle(ChatFormatting.GRAY),
                    Component.translatable("gui.crust_to_cosmos.common.shift_click_clear").withStyle(ChatFormatting.DARK_GRAY)
            ), mouseX, mouseY);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        double mx = mouseX - leftPos;
        double my = mouseY - topPos;
        if (onExport(mx, my)) {
            ModNetwork.sendIeExtAction(new IeExtActionPayload(
                    IeExtActionPayload.KIND_PROCESSOR, menu.masterPos, UniversalProcessorMenu.ACTION_TOGGLE_AUTO_EXPORT, 0));
            return true;
        }
        if (Screen.hasShiftDown()) {
            if (inRect(mx, my, IN_T0_X, TANK_Y, TANK_W, TANK_H)) {
                ModNetwork.sendIeExtAction(new IeExtActionPayload(
                        IeExtActionPayload.KIND_PROCESSOR, menu.masterPos, UniversalProcessorMenu.ACTION_CLEAR_IN_TANK, 0));
                return true;
            }
            if (inRect(mx, my, IN_T1_X, TANK_Y, TANK_W, TANK_H)) {
                ModNetwork.sendIeExtAction(new IeExtActionPayload(
                        IeExtActionPayload.KIND_PROCESSOR, menu.masterPos, UniversalProcessorMenu.ACTION_CLEAR_IN_TANK, 1));
                return true;
            }
            if (inRect(mx, my, OUT_T_X, TANK_Y, TANK_W, TANK_H)) {
                ModNetwork.sendIeExtAction(new IeExtActionPayload(
                        IeExtActionPayload.KIND_PROCESSOR, menu.masterPos, UniversalProcessorMenu.ACTION_CLEAR_OUT_TANK, 0));
                return true;
            }
        }
        ProcessorMode[] modes = ProcessorMode.values();
        for (int i = 0; i < modes.length; i++) {
            int bx = MODE_BTN_X0 + i * (MODE_BTN_W + MODE_BTN_GAP);
            if (inRect(mx, my, bx, MODE_BTN_Y, MODE_BTN_W, MODE_BTN_H)) {
                ModNetwork.sendIeExtAction(new IeExtActionPayload(
                        IeExtActionPayload.KIND_PROCESSOR, menu.masterPos, UniversalProcessorMenu.ACTION_SET_MODE, i));
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }
}
