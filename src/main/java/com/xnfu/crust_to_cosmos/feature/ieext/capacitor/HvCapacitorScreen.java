package com.xnfu.crust_to_cosmos.feature.ieext.capacitor;

import blusunrize.immersiveengineering.api.IEEnums.IOSideConfig;
import com.xnfu.crust_to_cosmos.client.multiblock.CtcMultiblockScreen;
import com.xnfu.crust_to_cosmos.core.network.IeExtActionPayload;
import com.xnfu.crust_to_cosmos.core.network.ModNetwork;
import com.xnfu.crust_to_cosmos.feature.multiblock.LongEnergyBuffer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

import java.util.List;

public class HvCapacitorScreen extends CtcMultiblockScreen<HvCapacitorMenu> {
    public static final ScreenRectangle TITLE_AREA = new ScreenRectangle(18, 8, 132, 13);
    // Index order follows HvCapacitorStructure.PORTS: top, west, east, back.
    private static final int[][] PORT_RECTS = {
            {68, 27, 16, 14}, {98, 27, 16, 14}, {128, 27, 16, 14},
            {46, 49, 14, 14}, {46, 69, 14, 14},
            {147, 49, 14, 14}, {147, 69, 14, 14},
            {80, 89, 16, 13}, {116, 89, 16, 13}
    };
    private static final int RS_BTN_X = 154, RS_BTN_Y = 8, RS_BTN_W = 67, RS_BTN_H = 13;

    public HvCapacitorScreen(HvCapacitorMenu menu, Inventory inv, Component title) {
        super(menu, inv, title, "hv_capacitor_bank", 118, 30, 76);
    }

    @Override
    protected String slotLabel(int index) {
        return index < HvCapacitorState.SLOT_DISCHARGE_0 ? "cap.charge" : "cap.discharge";
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        panel(g, menu.energy, menu.energyCapacity);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        heading(g, TITLE_AREA.width());
        button(g, RS_BTN_X, RS_BTN_Y, RS_BTN_W, RS_BTN_H,
                Component.translatable(GUI + "cap.rs_mode." + menu.redstoneMode.getKey()), 0xFF753E35);
        drawFittedString(g, Component.translatable(GUI + "cap.charge"), 10, 36, 34, INK, false);
        drawFittedString(g, Component.translatable(GUI + "cap.discharge"), 167, 36, 34, INK, false);

        for (int i = 0; i < PORT_RECTS.length; i++) {
            int[] r = PORT_RECTS[i];
            IOSideConfig mode = menu.portConfigs[i];
            int color = switch (mode) {
                case INPUT -> 0xFF366999;
                case OUTPUT -> 0xFFC16A26;
                case NONE -> STEEL;
            };
            keycap(g, r[0], r[1], r[2], r[3], color);
            int x = r[0] + r[2] / 2, y = r[1] + r[3] / 2;
            g.fill(x - 3, y - 1, x + 3, y + 1, INK);
            if (mode == IOSideConfig.INPUT)
                g.fill(x - 1, y - 3, x + 1, y + 3, INK);
            else if (mode == IOSideConfig.NONE)
                g.renderOutline(x - 4, y - 3, 8, 6, 0xFFAEAAA3);
        }
        double percent = 100.0 * menu.energy / Math.max(1L, menu.energyCapacity);
        String charge = menu.energy > 0 && percent < 0.1 ? "<0.1%"
                : menu.energy < menu.energyCapacity && percent > 99.9 ? ">99.9%"
                : String.format("%.1f%%", percent);
        g.drawCenteredString(font, charge, 104, 48, GOLD);
        String flow = (menu.netFePerTick >= 0 ? "+" : "") + LongEnergyBuffer.formatFe(menu.netFePerTick) + " FE/t";
        int color = menu.netFePerTick > 0 ? 0xFF88C977 : menu.netFePerTick < 0 ? 0xFFFF9856 : INK;
        drawFittedString(g, Component.literal(flow), Math.max(67, 104 - font.width(flow) / 2), 59, 74, color, false);
        Component eta = Component.literal("ETA " + LongEnergyBuffer.formatEta(menu.energy, menu.energyCapacity, menu.netFePerTick));
        drawFittedString(g, eta, Math.max(67, 104 - font.width(eta) / 2), 72, 74, INK, false);
        Component stored = storedEnergy(menu.energy, menu.energyCapacity);
        drawFittedString(g, stored, Math.max(8, 104 - font.width(stored) / 2), 104, 192, INK, false);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);

        int mx = mouseX - leftPos;
        int my = mouseY - topPos;

        if (onEnergy(mx, my)) {
            g.renderComponentTooltip(font, List.of(
                    storedEnergy(menu.energy, menu.energyCapacity).withStyle(ChatFormatting.GOLD),
                    Component.translatable("gui.crust_to_cosmos.cap.per_port_cap",
                            String.format("%,d", Integer.MAX_VALUE)).withStyle(ChatFormatting.GRAY)
            ), mouseX, mouseY);
        } else if (inRect(mx, my, RS_BTN_X, RS_BTN_Y, RS_BTN_W, RS_BTN_H)) {
            g.renderTooltip(font, Component.translatable("gui.crust_to_cosmos.cap.rs_mode.tip"), mouseX, mouseY);
        } else {
            for (int i = 0; i < PORT_RECTS.length; i++) {
                int[] r = PORT_RECTS[i];
                if (inRect(mx, my, r[0], r[1], r[2], r[3])) {
                    HvCapacitorStructure.CapPortDef def = HvCapacitorStructure.PORTS.get(i);
                    IOSideConfig mode = menu.portConfigs[i];
                    g.renderComponentTooltip(font, List.of(
                            Component.translatable("gui.crust_to_cosmos.cap.port." + def.key()).withStyle(ChatFormatting.WHITE),
                            Component.translatable("gui.crust_to_cosmos.cap.mode." + mode.getSerializedName()).withStyle(
                                    mode == IOSideConfig.INPUT ? ChatFormatting.AQUA :
                                            (mode == IOSideConfig.OUTPUT ? ChatFormatting.GOLD : ChatFormatting.GRAY)),
                            Component.translatable("gui.crust_to_cosmos.cap.click_cycle").withStyle(ChatFormatting.DARK_GRAY)
                    ), mouseX, mouseY);
                    break;
                }
            }
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        double mx = mouseX - leftPos;
        double my = mouseY - topPos;
        if (inRect(mx, my, RS_BTN_X, RS_BTN_Y, RS_BTN_W, RS_BTN_H)) {
            ModNetwork.sendIeExtAction(new IeExtActionPayload(
                    IeExtActionPayload.KIND_CAPACITOR, menu.masterPos, HvCapacitorMenu.ACTION_CYCLE_RS_MODE, 0));
            return true;
        }
        for (int i = 0; i < PORT_RECTS.length; i++) {
            int[] r = PORT_RECTS[i];
            if (inRect(mx, my, r[0], r[1], r[2], r[3])) {
                ModNetwork.sendIeExtAction(new IeExtActionPayload(
                        IeExtActionPayload.KIND_CAPACITOR, menu.masterPos, HvCapacitorMenu.ACTION_CYCLE_PORT, i));
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }
}
