package com.xnfu.crust_to_cosmos.client.advanced;

import com.xnfu.crust_to_cosmos.feature.advanced.AdvancedMachine;
import com.xnfu.crust_to_cosmos.feature.advanced.AdvancedMenu;
import com.xnfu.crust_to_cosmos.feature.advanced.AdvancedState;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.InventoryMenu;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;

import java.util.List;
import java.util.Locale;

import static com.xnfu.crust_to_cosmos.client.advanced.AdvancedClientInit.label;

public final class AdvancedScreen extends AbstractContainerScreen<AdvancedMenu> {
    public static final ScreenRectangle FLOW = new ScreenRectangle(138, 52, 24, 21);
    private static final ScreenRectangle TANK = new ScreenRectangle(124, 27, 12, 70);
    private static final ScreenRectangle ENERGY = new ScreenRectangle(281, 27, 10, 91);
    private static final ScreenRectangle EXPORT = new ScreenRectangle(221, 7, 72, 14);
    private static final ScreenRectangle MODE = new ScreenRectangle(197, 104, 77, 15);
    private static final int INK = 0xFFEBF4F5, GOLD = 0xFFFFCA72;
    private final int accent;
    private final boolean separator;
    private final ResourceLocation texture;

    public AdvancedScreen(AdvancedMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        texture = menu.machine.id.withPrefix("textures/gui/").withSuffix(".png");
        imageWidth = 302;
        imageHeight = 218;
        separator = menu.machine == AdvancedMachine.SEPARATOR;
        accent = separator ? 0xFF65F8F1 : 0xFFFF9ADB;
    }

    private static int fill(int amount, int total, int height) {
        if (amount <= 0 || total <= 0) return 0;
        if (amount >= total) return height;
        return Math.clamp((long) amount * height / total, 1, height - 1);
    }

    private static boolean inside(ScreenRectangle box, double x, double y) {
        return x >= box.left() && x < box.right() && y >= box.top() && y < box.bottom();
    }

    @Override protected void renderBg(GuiGraphics g, float partial, int mouseX, int mouseY) {
        g.blit(texture, leftPos, topPos, 0, 0, imageWidth, imageHeight, 512, 256);
        int energy = fill(menu.energy, AdvancedState.CAPACITY, ENERGY.height());
        int x = leftPos + ENERGY.left(), edge = topPos + ENERGY.bottom();
        if (energy > 0) {
            g.fill(x, edge - energy, x + ENERGY.width(), edge, 0xFF61DF99);
            g.fill(x, edge - energy, x + 2, edge, 0xFFA7FFC9);
        }
        int height = fill(menu.fluid.getAmount(), AdvancedState.TANK_CAPACITY, TANK.height());
        if (height > 0) {
            var ext = IClientFluidTypeExtensions.of(menu.fluid.getFluid());
            var still = ext.getStillTexture(menu.fluid);
            var sprite = still == null ? null : minecraft.getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(still);
            int tint = ext.getTintColor(menu.fluid);
            int tx = leftPos + TANK.left(), bottom = topPos + TANK.bottom();
            if (sprite == null || sprite.contents().name().equals(MissingTextureAtlasSprite.getLocation())) {
                g.fill(tx, bottom - height, tx + TANK.width(), bottom, tint | 0xFF000000);
            } else {
                g.enableScissor(tx, bottom - height, tx + TANK.width(), bottom);
                for (int dy = 0; dy < height; dy += 16)
                    g.blit(tx, bottom - dy - 16, 0, 16, 16, sprite, (tint >> 16 & 255) / 255f,
                            (tint >> 8 & 255) / 255f, (tint & 255) / 255f, tint >>> 24 == 0 ? 1 : (tint >>> 24) / 255f);
                g.disableScissor();
            }
        }
        for (var area : List.of(TANK, ENERGY)) {
            for (int i = 1; i < 8; i++) {
                int y = topPos + area.top() + area.height() * i / 8;
                g.fill(leftPos + area.left(), y, leftPos + area.left() + 5, y + 1, 0xA6FFFFFF);
            }
        }
    }

    private void text(GuiGraphics g, Component value, int x, int y, int width, int color) {
        int w = font.width(value);
        float scale = Math.min(1f, width / (float) Math.max(1, w));
        g.pose().pushPose();
        g.pose().translate(x + (width - w * scale) / 2, y + (1 - scale) * 4, 0);
        g.pose().scale(scale, scale, 1);
        g.drawString(font, value, 0, 0, color, false);
        g.pose().popPose();
    }

    @Override protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        int mx = mouseX - leftPos, my = mouseY - topPos;
        text(g, title, 24, 10, 193, INK);
        if (inside(EXPORT, mx, my)) g.renderOutline(221, 7, 72, 14, accent);
        text(g, common(menu.export ? "export_on" : "export_off"), 225, 10, 64, menu.export ? accent : INK);
        text(g, Component.literal("x" + menu.parallel), 139, 36, 22, accent);
        int percent = menu.time == 0 ? 0 : (int) (100L * menu.progress / menu.time);
        text(g, Component.literal(percent + "%"), 139, 80, 22, INK);
        int end = 140 + fill(menu.progress, menu.time, 20);
        for (int h = -6; h <= 6; h++) {
            int x0 = Math.abs(h) > 2 ? 153 : 140;
            int x1 = 160 - Math.abs(h);
            g.fill(x0, 62 + h, x1, 63 + h, inside(FLOW, mx, my) ? 0xFFA3B4C5 : 0xFF667A8A);
            if (end > x0) g.fill(x0, 62 + h, Math.min(end, x1), 63 + h, accent);
        }
        text(g, label("status." + menu.status.name().toLowerCase(Locale.ROOT)), 12, 108, 80,
                menu.status == AdvancedState.Status.RUNNING ? accent : INK);
        text(g, Component.literal(menu.power + " FE/t"), 98, 108, 96, GOLD);
        if (separator && menu.time == 0 && inside(MODE, mx, my)) g.renderOutline(197, 104, 77, 15, accent);
        text(g, label(separator ? menu.secondary ? "secondary" : "primary" : "refining"), 200, 108, 71,
                menu.secondary ? GOLD : accent);
    }

    private static Component common(String key) {
        return Component.translatable("gui.crust_to_cosmos.common." + key);
    }

    @Override public void render(GuiGraphics g, int x, int y, float partial) {
        super.render(g, x, y, partial);
        renderTooltip(g, x, y);
        if (!menu.getCarried().isEmpty()) return;
        int mx = x - leftPos, my = y - topPos;
        if (hoveredSlot != null && hoveredSlot.index < AdvancedMenu.MACHINE_SLOTS && !hoveredSlot.hasItem()) {
            g.renderTooltip(font, common(hoveredSlot.index < AdvancedMenu.BANK_SIZE ? "input" : "output"), x, y);
        } else if (inside(ENERGY, mx, my)) {
            g.renderComponentTooltip(font, List.of(Component.literal(String.format("%,d / %,d FE", menu.energy,
                    AdvancedState.CAPACITY)), label("limit", String.format("%,d", AdvancedState.POWER_LIMIT))), x, y);
        } else if (inside(TANK, mx, my)) {
            var amount = Component.literal(String.format("%,d / %,d mB", menu.fluid.getAmount(), AdvancedState.TANK_CAPACITY));
            g.renderComponentTooltip(font, menu.fluid.isEmpty() ? List.of(common("empty_tank"), amount)
                    : List.of(menu.fluid.getHoverName(), amount, common("shift_click_clear")), x, y);
        } else if (inside(MODE, mx, my) && separator) {
            g.renderTooltip(font, label(menu.time == 0 ? "switch" : "locked"), x, y);
        } else if ((mx >= 138 && mx < 162 && my >= 27 && my < 97 && !inside(FLOW, mx, my))
                || (mx >= 96 && mx < 196 && my >= 104 && my < 119)) {
            g.renderComponentTooltip(font, List.of(label("current_parallel", menu.parallel),
                    label("draw", String.format("%,d", menu.power)), Component.literal(
                            String.format("%,d / %,d t", menu.progress, menu.time)),
                    label("upgrades", menu.parallelUpgrades, menu.speedUpgrades, menu.efficiencyUpgrades),
                    label("next_batch", AdvancedState.parallelLimit(menu.parallelUpgrades),
                            15 * menu.speedUpgrades, 10 * menu.efficiencyUpgrades),
                    label("rounding")), x, y);
        }
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (button != 0 || !menu.getCarried().isEmpty()) return super.mouseClicked(x, y, button);
        double mx = x - leftPos, my = y - topPos;
        int action;
        if (inside(EXPORT, mx, my)) action = AdvancedMenu.EXPORT;
        else if (separator && menu.time == 0 && inside(MODE, mx, my)) action = AdvancedMenu.MODE;
        else if (hasShiftDown() && !menu.fluid.isEmpty() && inside(TANK, mx, my)) action = AdvancedMenu.CLEAR_TANK;
        else return super.mouseClicked(x, y, button);
        if (minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, action);
        return true;
    }
}
