package com.xnfu.crust_to_cosmos.feature.ieext.press;

import com.xnfu.crust_to_cosmos.client.multiblock.CtcMultiblockScreen;
import com.xnfu.crust_to_cosmos.core.network.IeExtActionPayload;
import com.xnfu.crust_to_cosmos.core.network.ModNetwork;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

public class HeavyPressScreen extends CtcMultiblockScreen<HeavyPressMenu> {
    public static final ScreenRectangle FLOW = new ScreenRectangle(83, 106, 46, 15);

    private static final int SWITCH_Y = 59, FILTER_Y = 71;
    private static final String PRESS = GUI + "press.";
    private static final List<Component> LABELS = java.util.stream.IntStream.range(0, HeavyPressState.MOLD_COUNT)
            .<Component>mapToObj(i -> Component.literal(number(i))).toList();

    public HeavyPressScreen(HeavyPressMenu menu, Inventory inv, Component title) {
        super(menu, inv, title, "heavy_metal_press", HeavyPressMenu.PANEL_HEIGHT, HeavyPressMenu.GRID_Y - 1, 54);
    }

    private static String number(int station) {
        return station < 9 ? "0" + (station + 1) : Integer.toString(station + 1);
    }

    @Override
    protected String slotLabel(int index) {
        if (index < HeavyPressState.SLOT_MOLD_END) return "press.mold";
        if (index < HeavyPressState.SLOT_IN_END) return "press.shared";
        if (index < HeavyPressState.SLOT_OUT_END) return "common.output";
        return "press.feed";
    }

    @Override
    protected Component emptySlotHint(int index) {
        if (index < HeavyPressState.SLOT_MOLD_END)
            return Component.translatable(PRESS + "mold", number(index));
        if (index >= HeavyPressState.SLOT_DEDICATED_START)
            return Component.translatable(PRESS + "feed", number(index - HeavyPressState.SLOT_DEDICATED_START));
        return super.emptySlotHint(index);
    }

    @Override
    protected List<Component> getTooltipFromContainerItem(ItemStack stack) {
        List<Component> lines = super.getTooltipFromContainerItem(stack);
        if (hoveredSlot == null || hoveredSlot.index >= HeavyPressState.TOTAL_SLOTS)
            return lines;
        List<Component> annotated = new ArrayList<>(lines);
        annotated.add(emptySlotHint(hoveredSlot.index).copy().withStyle(ChatFormatting.AQUA));
        return annotated;
    }

    @Override
    protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        panel(g, menu.energy, menu.energyCapacity);
        for (int i = 0; i < HeavyPressState.MOLD_COUNT; i++) {
            ItemStack filter = menu.moldFilter[i];
            if (!filter.isEmpty())
                g.renderFakeItem(filter, leftPos + HeavyPressMenu.stationX(i), topPos + FILTER_Y + 1);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        exportButton(g, menu.autoExport);
        flow(g, FLOW, menu.progress, menu.totalTicks, menu.parallel);
        status(g, "press.status." + menu.status.getKey(), 73, 128, 67);
        for (int i = 0; i < HeavyPressState.MOLD_COUNT; i++) {
            int sx = HeavyPressMenu.stationX(i) - 1;
            boolean locked = menu.lockedMoldSlot == i;
            boolean working = (menu.stationMask & (1 << i)) != 0;
            int color = locked ? WARNING : menu.moldEnabled[i] ? ON : STEEL;
            button(g, sx, SWITCH_Y, 18, 12, LABELS.get(i), color);
            if (locked)
                g.renderOutline(sx, HeavyPressMenu.MOLD_Y - 1, 18, 18, GOLD);
            if (working)
                g.renderOutline(sx, HeavyPressMenu.FEED_Y - 1, 18, 18, 0xFF99EA82);
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        super.render(g, mouseX, mouseY, partialTick);

        int mx = mouseX - leftPos;
        int my = mouseY - topPos;
        if (onEnergy(mx, my)) {
            g.renderTooltip(font, storedEnergy(menu.energy, menu.energyCapacity), mouseX, mouseY);
            return;
        }
        for (int i = 0; i < HeavyPressState.MOLD_COUNT; i++) {
            int sx = HeavyPressMenu.stationX(i) - 1;
            if (inRect(mx, my, sx, SWITCH_Y, 18, 12)) {
                g.renderComponentTooltip(font, List.of(
                        Component.translatable(PRESS + "feed", number(i)).withStyle(ChatFormatting.AQUA),
                        Component.translatable(menu.moldEnabled[i] ? "options.on" : "options.off")
                                .withStyle(menu.moldEnabled[i] ? ChatFormatting.GREEN : ChatFormatting.RED),
                        Component.translatable("gui.crust_to_cosmos.press.mold_toggle_tip").withStyle(ChatFormatting.WHITE),
                        Component.translatable("gui.crust_to_cosmos.press.mold_lock_tip").withStyle(ChatFormatting.YELLOW)
                ), mouseX, mouseY);
                return;
            }
            if (inRect(mx, my, sx, FILTER_Y, 18, 18)) {
                g.renderComponentTooltip(font, List.of(
                        Component.translatable(PRESS + "filter_title", number(i)).withStyle(ChatFormatting.AQUA),
                        menu.moldFilter[i].isEmpty()
                                ? Component.translatable("gui.crust_to_cosmos.press.filter_any").withStyle(ChatFormatting.GRAY)
                                : menu.moldFilter[i].getHoverName().copy().withStyle(ChatFormatting.GREEN),
                        Component.translatable("gui.crust_to_cosmos.press.filter_hint").withStyle(ChatFormatting.DARK_GRAY)
                ), mouseX, mouseY);
                return;
            }
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        double mx = mouseX - leftPos;
        double my = mouseY - topPos;
        if (onExport(mx, my)) {
            ModNetwork.sendIeExtAction(new IeExtActionPayload(
                    IeExtActionPayload.KIND_PRESS, menu.masterPos, HeavyPressMenu.ACTION_TOGGLE_AUTO_EXPORT, 0));
            return true;
        }
        for (int i = 0; i < HeavyPressState.MOLD_COUNT; i++) {
            int sx = HeavyPressMenu.stationX(i) - 1;
            if (inRect(mx, my, sx, SWITCH_Y, 18, 12)) {
                int action = (button == 1) ? HeavyPressMenu.ACTION_LOCK_MOLD : HeavyPressMenu.ACTION_TOGGLE_MOLD;
                ModNetwork.sendIeExtAction(new IeExtActionPayload(
                        IeExtActionPayload.KIND_PRESS, menu.masterPos, action, i));
                return true;
            }
            if (inRect(mx, my, sx, FILTER_Y, 18, 18)) {
                int action = (button == 1) ? HeavyPressMenu.ACTION_CLEAR_FILTER : HeavyPressMenu.ACTION_SET_FILTER;
                ModNetwork.sendIeExtAction(new IeExtActionPayload(
                        IeExtActionPayload.KIND_PRESS, menu.masterPos, action, i));
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }
}
