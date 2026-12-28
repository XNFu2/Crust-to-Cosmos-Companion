package com.xnfu.crust_to_cosmos.client.multiblock;

import blusunrize.immersiveengineering.client.utils.GuiHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.InventoryMenu;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.fluids.FluidStack;

/** Shared instrument panel. Machine controls use local GUI coordinates. */
public abstract class CtcMultiblockScreen<T extends AbstractContainerMenu> extends AbstractContainerScreen<T> {
    protected static final int STEEL = 0xFF555355, ON = 0xFF466743, WARNING = 0xFFA35024;
    protected static final int INK = 0xFFECE6D8, GOLD = 0xFFFFCA6A;
    protected static final String GUI = "gui.crust_to_cosmos.";

    private static final ResourceLocation INVENTORY =
            ResourceLocation.fromNamespaceAndPath("immersiveengineering", "textures/gui/arc_furnace.png");
    private final ResourceLocation texture;
    private final ScreenRectangle energyArea;
    private int pointerX, pointerY;

    protected CtcMultiblockScreen(T menu, Inventory playerInv, Component title, String panel,
                                  int panelHeight, int energyY, int energyHeight) {
        super(menu, playerInv, title);
        texture = ResourceLocation.fromNamespaceAndPath("crust_to_cosmos", "textures/gui/" + panel + ".png");
        imageWidth = 230;
        imageHeight = panelHeight + 90;
        // generate_machine_panels.py draws the bevel outside the entire tube rectangle.
        energyArea = new ScreenRectangle(209, energyY, 10, energyHeight);
    }

    protected void panel(GuiGraphics g, long energy, long capacity) {
        g.blit(texture, leftPos, topPos, 0, 0, imageWidth, imageHeight - 90, 256, 256);
        g.blit(INVENTORY, leftPos + 27, topPos + imageHeight - 90, 0, 118, 176, 89, 256, 256);
        int filled = filledPixels(energy, capacity, energyArea.height());
        if (filled > 0) {
            int bottom = topPos + energyArea.bottom();
            // IE EnergyInfoArea colours, with our long-valued storage and panel-specific height.
            g.fillGradient(leftPos + energyArea.left(), bottom - filled, leftPos + energyArea.right(), bottom,
                    0xFFB51500, 0xFF600B00);
        }
    }

    protected boolean onEnergy(double mx, double my) {
        return inRect(mx, my, energyArea.left(), energyArea.top(), energyArea.width(), energyArea.height());
    }

    protected static MutableComponent storedEnergy(long stored, long capacity) {
        return Component.literal(String.format("%,d / %,d FE", stored, capacity));
    }

    /** Reserve the empty and full pixels for the exact endpoints, even above double's integer precision. */
    private static int filledPixels(long amount, long capacity, int length) {
        if (amount <= 0 || capacity <= 0) return 0;
        if (amount >= capacity) return length;
        return Math.clamp(Math.round((double) amount / capacity * length), 1, length - 1);
    }

    protected void flow(GuiGraphics g, ScreenRectangle area, int progress, int total, int parallel) {
        int x = area.left(), w = area.width(), half = area.height() / 2, y = area.top() + half;
        int fill = filledPixels(progress, total, w);
        for (int i = -half; i <= half; i++) {
            int start = Math.abs(i) > half / 2 ? area.right() - half - 1 : x;
            int end = area.right() - Math.abs(i);
            g.fill(start, y + i + 1, end + 1, y + i + 2, 0xFF96918D);
            g.fill(start, y + i, end, y + i + 1, 0xFF302F30);
            if (start < x + fill)
                g.fill(start, y + i, Math.min(end, x + fill), y + i + 1, i < -1 ? GOLD : 0xFFDB7D27);
        }
        if (parallel > 0)
            g.drawCenteredString(font, "x" + parallel, x + w / 2, y - 18, GOLD);
    }

    protected void tank(GuiGraphics g, int x, int y, int w, int h, FluidStack fluid, int capacity) {
        x += leftPos;
        y += topPos;
        int filled = fluid == null || fluid.isEmpty() ? 0 : filledPixels(fluid.getAmount(), capacity, h);
        if (filled > 0) {
            int top = y + h - filled;
            IClientFluidTypeExtensions ext = IClientFluidTypeExtensions.of(fluid.getFluid());
            ResourceLocation still = ext.getStillTexture(fluid);
            int tint = ext.getTintColor(fluid);
            TextureAtlasSprite sprite = still == null ? null :
                    Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(still);
            if (sprite == null || sprite.contents().name().equals(MissingTextureAtlasSprite.getLocation())) {
                g.fill(x, top, x + w, y + h, tint | 0xFF000000);
            } else {
                // IE clips partial tiles by UV. Keep a visible fallback for fluids returning bare RGB.
                int alpha = tint >>> 24;
                GuiHelper.drawRepeatedSprite(g.bufferSource().getBuffer(RenderType.translucent()), g.pose(),
                        x, top, w, filled, sprite.contents().width(), sprite.contents().height(),
                        sprite.getU0(), sprite.getU1(), sprite.getV0(), sprite.getV1(),
                        (tint >> 16 & 255) / 255f, (tint >> 8 & 255) / 255f, (tint & 255) / 255f,
                        alpha == 0 ? 1f : alpha / 255f);
                g.flush();
            }
        }
        // Like IE's tank overlay, mark eighths of the entire scale, including the empty part.
        for (int i = 1; i < 8; i++) {
            int tick = y + Math.round((h - 1) * i / 8f);
            g.fill(x, tick, x + w / 2, tick + 1, 0x80FFFFFF);
        }
    }

    protected void heading(GuiGraphics g, int width) {
        drawFittedString(g, title, 18, 10, width, INK, false);
    }

    protected void status(GuiGraphics g, String key, int x, int y, int width) {
        g.fill(x, y, x + width, y + 12, 0xFF353436);
        drawFittedString(g, Component.translatable(GUI + key), x + 3, y + 2, width - 6, GOLD, false);
    }

    protected void button(GuiGraphics g, int x, int y, int w, int h, Component label, int color) {
        boolean lit = color == ON || color == WARNING;
        keycap(g, x, y, w, h, lit ? 0xFF403E3D : color);
        if (lit) {
            // A backlit slit above the label follows the brass selector on the machine.
            g.fill(x + 2, y + 1, x + w - 2, y + 2, color == WARNING ? 0xFFFF9834 : 0xFF96C779);
        }
        drawFittedString(g, label, x + Math.max(3, (w - font.width(label)) / 2),
                y + (h - 8) / 2, w - 6, color == WARNING ? GOLD : INK, false);
    }

    protected void keycap(GuiGraphics g, int x, int y, int w, int h, int color) {
        boolean hover = inRect(pointerX, pointerY, x, y, w, h);
        g.fill(x, y, x + w, y + h, hover ? GOLD : 0xFF252325);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, color);
        g.fill(x + 1, y + 1, x + w - 1, y + 2, 0x55FFFFFF);
        g.fill(x + 1, y + 2, x + 2, y + h - 1, 0x44FFFFFF);
        g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, 0x66000000);
        g.fill(x + w - 2, y + 2, x + w - 1, y + h - 2, 0x55000000);
    }

    protected void exportButton(GuiGraphics g, boolean enabled) {
        heading(g, 132);
        button(g, 154, 8, 67, 13, Component.translatable(GUI + (enabled ? "common.export_on" : "common.export_off")),
                enabled ? ON : STEEL);
    }

    protected boolean onExport(double mx, double my) {
        return inRect(mx, my, 154, 8, 67, 13);
    }

    protected void drawFittedString(GuiGraphics g, Component text, int x, int y, int maxWidth, int color, boolean shadow) {
        String s = text.getString();
        int w = font.width(s);
        if (w <= maxWidth || maxWidth <= 0) {
            g.drawString(font, s, x, y, color, shadow);
            return;
        }
        float scale = (float) maxWidth / (float) w;
        g.pose().pushPose();
        g.pose().translate(x, y + (1.0F - scale) * 4.0F, 0.0F);
        g.pose().scale(scale, scale, 1.0F);
        g.drawString(font, s, 0, 0, color, shadow);
        g.pose().popPose();
    }

    protected static boolean inRect(double mx, double my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    protected abstract String slotLabel(int index);

    protected Component emptySlotHint(int index) {
        return Component.translatable(GUI + slotLabel(index));
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        pointerX = mouseX - leftPos;
        pointerY = mouseY - topPos;
        // ContainerScreen already applies the background blur once on 1.21.1.
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
        if (hoveredSlot != null && !hoveredSlot.hasItem() && menu.getCarried().isEmpty()
                && hoveredSlot.index < menu.slots.size() - 36) {
            g.renderTooltip(font, emptySlotHint(hoveredSlot.index), mouseX, mouseY);
        }
    }
}
