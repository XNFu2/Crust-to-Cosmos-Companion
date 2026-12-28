package com.xnfu.crust_to_cosmos.feature.radar.client;

import com.xnfu.crust_to_cosmos.compat.veinmap.VeinDisplayHelper;
import com.xnfu.crust_to_cosmos.feature.radar.GeologicalRadarBlockEntity;
import com.xnfu.crust_to_cosmos.feature.radar.GeologicalRadarMenu;
import com.xnfu.crust_to_cosmos.feature.veinmap.VeinCategory;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.level.ChunkPos;

import java.util.ArrayList;
import java.util.List;

/**
 * Authentic IE-styled 17x17 chunk sonar radar screen inspired by IE's Radio Tower GUI
 * and IG's Metal Detector: riveted brushed steel upper chassis, amber/brass CRT phosphor
 * radar display with 'N' compass badge, and treated-wood plank lower inventory crate.
 */
public class GeologicalRadarScreen extends AbstractContainerScreen<GeologicalRadarMenu> {
    private static final ResourceLocation TEXTURE =
            ResourceLocation.fromNamespaceAndPath("crust_to_cosmos", "textures/gui/geological_radar.png");
    private static final int CELL_PITCH = 4;
    private static final int CELL_SIZE = 3;
    private static final int RADAR_SIZE_PX = GeologicalRadarBlockEntity.RADAR_SIZE * CELL_PITCH - 1;
    private static final int RADAR_X = 54;
    private static final int RADAR_Y = 10;

    private static final int BAR_Y = 12;
    private static final int BAR_W = 7;
    private static final int BAR_H = 64;
    private static final int PROGRESS_X = 39;
    private static final int ENERGY_X = 128;

    private static final int COLOR_EMPTY_CELL = 0xFF141A14;
    private static final int COLOR_GRID = 0xFF1D241C;
    private static final int COLOR_ORIGIN = 0xFFF2E8CE;
    private static final int COLOR_ENERGY = 0xFFD9531E;
    private static final int COLOR_PROGRESS = 0xFFE6A428;
    private static final int COLOR_PROGRESS_IDLE = 0xFF7D6333;
    private static final int COLOR_PING_AMBER = 0xD4A843;

    private static final long BLIP_DURATION_MS = 650L;
    private static final float[] CELL_DIST = new float[GeologicalRadarBlockEntity.TOTAL_CELLS];

    static {
        int center = GeologicalRadarBlockEntity.RADAR_RADIUS;
        for (int gz = 0; gz < GeologicalRadarBlockEntity.RADAR_SIZE; gz++) {
            for (int gx = 0; gx < GeologicalRadarBlockEntity.RADAR_SIZE; gx++) {
                CELL_DIST[gz * GeologicalRadarBlockEntity.RADAR_SIZE + gx] =
                        (float) Math.hypot(gx - center, gz - center);
            }
        }
    }

    private final long[] blipStarts = new long[GeologicalRadarBlockEntity.TOTAL_CELLS];
    private float lastRing = 0.0F;
    private boolean ringPrimed = false;
    private float pingPhase = 0.0F;
    private long lastFrameNanos = 0L;

    private Button modeButton;
    private Button rescanButton;
    private Button syncButton;

    public GeologicalRadarScreen(GeologicalRadarMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageWidth = 176;
        this.imageHeight = 166;
        this.inventoryLabelY = 73;
    }

    @Override
    protected void init() {
        super.init();
        int btnX = this.leftPos + 140;
        int btnW = 31;
        int btnH = 16;

        modeButton = Button.builder(Component.empty(), b -> sendMenuButton(GeologicalRadarMenu.BUTTON_CYCLE_MODE))
                .bounds(btnX, this.topPos + 14, btnW, btnH).build();
        rescanButton = Button.builder(Component.translatable("gui.crust_to_cosmos.radar.rescan"),
                        b -> sendMenuButton(GeologicalRadarMenu.BUTTON_RESCAN))
                .bounds(btnX, this.topPos + 34, btnW, btnH).build();
        syncButton = Button.builder(Component.translatable("gui.crust_to_cosmos.radar.sync"),
                        b -> sendMenuButton(GeologicalRadarMenu.BUTTON_SYNC_MAP))
                .bounds(btnX, this.topPos + 54, btnW, btnH).build();

        this.addRenderableWidget(modeButton);
        this.addRenderableWidget(rescanButton);
        this.addRenderableWidget(syncButton);
        updateModeButtonLabel();
    }

    private void sendMenuButton(int buttonId) {
        if (this.minecraft != null && this.minecraft.gameMode != null) {
            this.minecraft.gameMode.handleInventoryButtonClick(this.menu.containerId, buttonId);
        }
    }

    private void updateModeButtonLabel() {
        if (modeButton == null) {
            return;
        }
        String key = switch (this.menu.getDisplayMode()) {
            case GeologicalRadarBlockEntity.MODE_IE_ONLY -> "gui.crust_to_cosmos.radar.mode_ie";
            case GeologicalRadarBlockEntity.MODE_IP_ONLY -> "gui.crust_to_cosmos.radar.mode_ip";
            default -> "gui.crust_to_cosmos.radar.mode_all";
        };
        modeButton.setMessage(Component.translatable(key));
    }

    @Override
    protected void renderBg(GuiGraphics guiGraphics, float partialTick, int mouseX, int mouseY) {
        int x = this.leftPos;
        int y = this.topPos;

        guiGraphics.blit(TEXTURE, x, y, 0, 0, this.imageWidth, this.imageHeight, 256, 256);

        // Left stats box text inside recessed brass-divided bay
        guiGraphics.drawString(this.font, "IE", x + 10, y + 17, 0xFFE6A428, true);
        guiGraphics.drawString(this.font, Integer.toString(this.menu.getIeCount()), x + 10, y + 28, 0xFFF2ECE1, false);
        guiGraphics.drawString(this.font, "IP", x + 10, y + 48, 0xFF6DA8CC, true);
        guiGraphics.drawString(this.font, Integer.toString(this.menu.getIpCount()), x + 10, y + 59, 0xFFF2ECE1, false);

        // Progress & RF energy bars inside PNG troughs
        drawVerticalBar(guiGraphics, x + PROGRESS_X, y + BAR_Y,
                this.menu.getProgress() / 100.0F,
                this.menu.isIdle() ? COLOR_PROGRESS_IDLE : COLOR_PROGRESS);
        drawVerticalBar(guiGraphics, x + ENERGY_X, y + BAR_Y,
                this.menu.getEnergyStored() / (float) Math.max(1, this.menu.getEnergyCapacity()),
                COLOR_ENERGY);

        renderRadar(guiGraphics, x + RADAR_X, y + RADAR_Y);
    }

    private void renderRadar(GuiGraphics guiGraphics, int rx, int ry) {
        GeologicalRadarBlockEntity radar = this.menu.getRadar();
        int mode = this.menu.getDisplayMode();
        boolean powered = this.menu.getEnergyStored() > 0;

        guiGraphics.fill(rx, ry, rx + RADAR_SIZE_PX, ry + RADAR_SIZE_PX, COLOR_GRID);

        for (int gz = 0; gz < GeologicalRadarBlockEntity.RADAR_SIZE; gz++) {
            for (int gx = 0; gx < GeologicalRadarBlockEntity.RADAR_SIZE; gx++) {
                int cx = rx + gx * CELL_PITCH;
                int cy = ry + gz * CELL_PITCH;
                int color = COLOR_EMPTY_CELL;

                if (radar != null && powered) {
                    byte flags = radar.getCellFlags(gx, gz);
                    boolean hasIe = (flags & GeologicalRadarBlockEntity.FLAG_IE) != 0 && mode != GeologicalRadarBlockEntity.MODE_IP_ONLY;
                    boolean hasIp = (flags & GeologicalRadarBlockEntity.FLAG_IP) != 0 && mode != GeologicalRadarBlockEntity.MODE_IE_ONLY;
                    boolean depleted = (flags & GeologicalRadarBlockEntity.FLAG_DEPLETED) != 0;

                    if (hasIe && hasIp) {
                        color = 0xFF69C46C; // Both IE & IP overlap
                    } else if (hasIp) {
                        color = depleted ? 0xFF2B5266 : 0xFF4BA3C7;
                    } else if (hasIe) {
                        color = depleted ? 0xFF7A5E28 : 0xFFE6A428;
                    }
                }

                guiGraphics.fill(cx, cy, cx + CELL_SIZE, cy + CELL_SIZE, color);
            }
        }

        // Animated sonar ring when powered
        if (powered) {
            float ring = advanceRing();
            drawRing(guiGraphics, rx, ry, ring, this.menu.isIdle() ? 0.25F : 0.55F);
            trackBlips(radar, ring, mode);
            renderBlips(guiGraphics, rx, ry);
        } else {
            guiGraphics.fill(rx, ry, rx + RADAR_SIZE_PX, ry + RADAR_SIZE_PX, 0x99000000);
            Component offline = Component.translatable("gui.crust_to_cosmos.radar.offline");
            int ow = this.font.width(offline);
            guiGraphics.drawString(this.font, offline, rx + (RADAR_SIZE_PX - ow) / 2, ry + RADAR_SIZE_PX / 2 - 4, 0xFFFF5252, true);
        }

        // Origin player/radar marker at center cell (8, 8)
        int ox = rx + GeologicalRadarBlockEntity.RADAR_RADIUS * CELL_PITCH;
        int oy = ry + GeologicalRadarBlockEntity.RADAR_RADIUS * CELL_PITCH;
        guiGraphics.fill(ox, oy, ox + CELL_SIZE, oy + CELL_SIZE, COLOR_ORIGIN);
    }

    private float advanceRing() {
        long now = System.nanoTime();
        if (lastFrameNanos == 0L) {
            lastFrameNanos = now;
        }
        float dt = Math.min(0.1F, (now - lastFrameNanos) / 1_000_000_000.0F);
        lastFrameNanos = now;
        float speed = this.menu.isIdle() ? 3.5F : 11.0F;
        pingPhase += dt * speed;
        float maxRadius = GeologicalRadarBlockEntity.RADAR_RADIUS + 4.0F;
        if (pingPhase > maxRadius) {
            pingPhase = 0.0F;
            ringPrimed = false;
        }
        return pingPhase;
    }

    private void drawRing(GuiGraphics guiGraphics, int rx, int ry, float radius, float alphaScale) {
        if (radius <= 0.5F || radius > GeologicalRadarBlockEntity.RADAR_RADIUS + 1.0F) {
            return;
        }
        int alpha = Math.round(alphaScale * 170.0F);
        int argb = (alpha << 24) | COLOR_PING_AMBER;
        for (int gz = 0; gz < GeologicalRadarBlockEntity.RADAR_SIZE; gz++) {
            int row = gz * GeologicalRadarBlockEntity.RADAR_SIZE;
            for (int gx = 0; gx < GeologicalRadarBlockEntity.RADAR_SIZE; gx++) {
                float dist = CELL_DIST[row + gx];
                if (Math.abs(dist - radius) <= 0.55F) {
                    int cx = rx + gx * CELL_PITCH;
                    int cy = ry + gz * CELL_PITCH;
                    guiGraphics.fill(cx, cy, cx + CELL_SIZE, cy + CELL_SIZE, argb);
                }
            }
        }
    }

    private void trackBlips(GeologicalRadarBlockEntity radar, float ring, int mode) {
        if (radar == null) {
            return;
        }
        if (!ringPrimed) {
            lastRing = ring;
            ringPrimed = true;
            return;
        }
        long nowMs = System.currentTimeMillis();
        for (int gz = 0; gz < GeologicalRadarBlockEntity.RADAR_SIZE; gz++) {
            int row = gz * GeologicalRadarBlockEntity.RADAR_SIZE;
            for (int gx = 0; gx < GeologicalRadarBlockEntity.RADAR_SIZE; gx++) {
                byte flags = radar.getCellFlags(gx, gz);
                boolean hasIe = (flags & GeologicalRadarBlockEntity.FLAG_IE) != 0 && mode != GeologicalRadarBlockEntity.MODE_IP_ONLY;
                boolean hasIp = (flags & GeologicalRadarBlockEntity.FLAG_IP) != 0 && mode != GeologicalRadarBlockEntity.MODE_IE_ONLY;
                if (!hasIe && !hasIp) {
                    continue;
                }
                int idx = row + gx;
                float dist = CELL_DIST[idx];
                if (dist >= lastRing && dist <= ring) {
                    blipStarts[idx] = nowMs;
                }
            }
        }
        lastRing = ring;
    }

    private void renderBlips(GuiGraphics guiGraphics, int rx, int ry) {
        long nowMs = System.currentTimeMillis();
        for (int gz = 0; gz < GeologicalRadarBlockEntity.RADAR_SIZE; gz++) {
            for (int gx = 0; gx < GeologicalRadarBlockEntity.RADAR_SIZE; gx++) {
                long start = blipStarts[gz * GeologicalRadarBlockEntity.RADAR_SIZE + gx];
                if (start <= 0L) {
                    continue;
                }
                long elapsed = nowMs - start;
                if (elapsed < 0L || elapsed >= BLIP_DURATION_MS) {
                    continue;
                }
                float t = 1.0F - (elapsed / (float) BLIP_DURATION_MS);
                int alpha = Math.round(t * 210.0F);
                int cx = rx + gx * CELL_PITCH;
                int cy = ry + gz * CELL_PITCH;
                guiGraphics.fill(cx, cy, cx + CELL_SIZE, cy + CELL_SIZE, (alpha << 24) | 0xFFFFFF);
            }
        }
    }

    private static void drawVerticalBar(GuiGraphics guiGraphics, int x, int y, float ratio, int color) {
        float clamped = Math.max(0.0F, Math.min(1.0F, ratio));
        int fillH = Math.round((BAR_H - 2) * clamped);
        if (fillH > 0) {
            guiGraphics.fill(x + 1, y + BAR_H - 1 - fillH, x + BAR_W - 1, y + BAR_H - 1, color);
        }
    }

    @Override
    protected void renderLabels(GuiGraphics guiGraphics, int mouseX, int mouseY) {
        // Intentional: title is omitted to preserve IE's amber 'N' compass badge above the CRT radar bezel.
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        updateModeButtonLabel();
        super.render(guiGraphics, mouseX, mouseY, partialTick);
        this.renderTooltip(guiGraphics, mouseX, mouseY);
        renderRadarTooltips(guiGraphics, mouseX, mouseY);
    }

    private void renderRadarTooltips(GuiGraphics guiGraphics, int mouseX, int mouseY) {
        int rx = this.leftPos + RADAR_X;
        int ry = this.topPos + RADAR_Y;
        int px = this.leftPos + PROGRESS_X;
        int ex = this.leftPos + ENERGY_X;
        int by = this.topPos + BAR_Y;

        if (isOver(mouseX, mouseY, ex, by, BAR_W, BAR_H)) {
            guiGraphics.renderTooltip(
                    this.font,
                    Component.translatable(
                            "tooltip.crust_to_cosmos.geological_radar.energy",
                            this.menu.getEnergyStored(),
                            this.menu.getEnergyCapacity()
                    ),
                    mouseX,
                    mouseY
            );
            return;
        }
        if (isOver(mouseX, mouseY, px, by, BAR_W, BAR_H)) {
            Component state = Component.translatable(
                    this.menu.isIdle()
                            ? "gui.crust_to_cosmos.radar.state_idle"
                            : (this.menu.isSweeping()
                            ? "gui.crust_to_cosmos.radar.state_scanning"
                            : "gui.crust_to_cosmos.radar.offline")
            );
            guiGraphics.renderTooltip(
                    this.font,
                    Component.translatable("gui.crust_to_cosmos.radar.progress", this.menu.getProgress(), state),
                    mouseX,
                    mouseY
            );
            return;
        }

        if (isOver(mouseX, mouseY, rx, ry, RADAR_SIZE_PX, RADAR_SIZE_PX)) {
            int gx = (mouseX - rx) / CELL_PITCH;
            int gz = (mouseY - ry) / CELL_PITCH;
            if (gx >= 0 && gx < GeologicalRadarBlockEntity.RADAR_SIZE && gz >= 0 && gz < GeologicalRadarBlockEntity.RADAR_SIZE) {
                GeologicalRadarBlockEntity radar = this.menu.getRadar();
                ChunkPos origin = new ChunkPos(this.menu.getBlockPos());
                int chunkX = origin.x + (gx - GeologicalRadarBlockEntity.RADAR_RADIUS);
                int chunkZ = origin.z + (gz - GeologicalRadarBlockEntity.RADAR_RADIUS);

                List<Component> lines = new ArrayList<>();
                lines.add(Component.translatable("gui.crust_to_cosmos.radar.chunk", chunkX, chunkZ)
                        .withStyle(ChatFormatting.GRAY));

                if (gx == GeologicalRadarBlockEntity.RADAR_RADIUS && gz == GeologicalRadarBlockEntity.RADAR_RADIUS) {
                    lines.add(Component.translatable("gui.crust_to_cosmos.radar.origin")
                            .withStyle(ChatFormatting.WHITE));
                }

                if (radar != null) {
                    List<GeologicalRadarBlockEntity.RadarDeposit> list = radar.getDepositsAtGrid(gx, gz);
                    if (list.isEmpty()) {
                        lines.add(Component.translatable("gui.crust_to_cosmos.radar.empty")
                                .withStyle(ChatFormatting.DARK_GRAY));
                    } else {
                        for (GeologicalRadarBlockEntity.RadarDeposit d : list) {
                            Component name = VeinDisplayHelper.getDisplayName(d.category(), d.mineralId(), d.primaryProduct());
                            Component tag = Component.translatable(d.category().getShortTranslationKey());
                            String detail;
                            if (d.category() == VeinCategory.IP_RESERVOIR) {
                                detail = d.capacity() < 0L
                                        ? Component.translatable("veinmap.crust_to_cosmos.value.infinite").getString()
                                        : VeinDisplayHelper.formatAmountCompact(d.amount()) + " mB";
                            } else {
                                int pct = d.capacity() > 0L ? (int) Math.round(d.amount() * 100.0D / d.capacity()) : 0;
                                detail = pct + "%";
                            }
                            lines.add(Component.literal("• ")
                                    .append(tag.copy().withStyle(d.category() == VeinCategory.IP_RESERVOIR
                                            ? ChatFormatting.AQUA : ChatFormatting.GOLD))
                                    .append(" ")
                                    .append(name.copy().withStyle(d.depleted() ? ChatFormatting.GRAY : ChatFormatting.WHITE))
                                    .append(Component.literal(" (" + detail + ")").withStyle(ChatFormatting.YELLOW)));
                        }
                    }
                }
                guiGraphics.renderComponentTooltip(this.font, lines, mouseX, mouseY);
            }
        }
    }

    private static boolean isOver(int mx, int my, int x, int y, int w, int h) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }
}
