package com.xnfu.crust_to_cosmos.client.advanced;

import com.xnfu.crust_to_cosmos.feature.advanced.AdvancedMachine;
import com.xnfu.crust_to_cosmos.feature.advanced.AdvancedSocket;
import com.xnfu.crust_to_cosmos.feature.multiblock.CtcPartVisualRole;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.xnfu.crust_to_cosmos.client.advanced.AdvancedClientInit.label;

/** Top-down view through the actual formation template. The controller always faces the reader. */
public final class AssemblyGuide extends Screen {
    private static final int W = 306, H = 230, GRID = 154;
    private static final int INK = 0xFFEAF4F6, MUTED = 0xFFB3C3CE;
    private static final Map<AdvancedMachine, Integer> LAST_LAYER = new EnumMap<>(AdvancedMachine.class);
    private final AdvancedMachine.Layout layout;
    private final List<Material> materials;
    private final Map<BlockPos, Material> cells = new HashMap<>();
    private final Screen parent;
    private final int accent;
    private int layer, left, top;
    private Material selection;

    public record Material(ItemStack stack, int[] layers, int total) {}

    public static List<Material> materials(AdvancedMachine machine) {
        var layout = machine.layout;
        Map<Item, int[]> counts = new HashMap<>();
        for (var pos : layout.getBlueprint().keySet()) {
            var item = layout.getTemplateState(pos).getBlock().asItem();
            counts.computeIfAbsent(item, unused -> new int[layout.sizeY()])[pos.getY()]++;
        }
        return counts.entrySet().stream().map(e -> new Material(new ItemStack(e.getKey()), e.getValue(),
                java.util.Arrays.stream(e.getValue()).sum()))
                .sorted(Comparator.comparingInt(Material::total).reversed()
                        .thenComparing(m -> m.stack().getDescriptionId())).toList();
    }

    private final AdvancedMachine machine;

    public AssemblyGuide(AdvancedMachine machine) {
        this(machine, null);
    }

    public AssemblyGuide(AdvancedMachine machine, Screen parent) {
        super(machine.title());
        this.machine = machine;
        this.parent = parent;
        layout = machine.layout;
        layer = LAST_LAYER.getOrDefault(machine, 0);
        accent = machine == AdvancedMachine.TOWER ? 0xFFFF9ADB : 0xFF65F8F1;
        materials = materials(machine);
        for (var pos : layout.getBlueprint().keySet()) {
            var item = layout.getTemplateState(pos).getBlock().asItem();
            for (var material : materials) if (material.stack().is(item)) cells.put(pos, material);
        }
    }

    @Override protected void init() {
        left = (width - W) / 2;
        top = (height - H) / 2;
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { minecraft.setScreen(parent); }

    private Material materialAt(double x, double y) {
        int index = (int) ((y - 57) / 20);
        return x >= 174 && x < W - 7 && y >= 57 && index < materials.size() ? materials.get(index) : null;
    }

    private void changeLayer(int delta) {
        layer = Math.clamp(layer + delta, 0, layout.sizeY() - 1);
        LAST_LAYER.put(machine, layer);
    }

    @Override public boolean mouseScrolled(double x, double y, double dx, double dy) {
        changeLayer((int) Math.signum(dy));
        return true;
    }

    @Override public boolean mouseClicked(double x, double y, int button) {
        if (button != 0) return super.mouseClicked(x, y, button);
        x -= left;
        y -= top;
        var material = materialAt(x, y);
        if (material != null) selection = selection == material ? null : material;
        else if (y >= 208 && y <= 224 && x >= 10 && x < 33) changeLayer(-1);
        else if (y >= 208 && y <= 224 && x >= 141 && x < 164) changeLayer(1);
        else if (x >= W - 22 && x < W - 4 && y >= 4 && y < 20) onClose();
        else selection = null;
        return true;
    }

    @Override public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_RIGHT) changeLayer(1);
        else if (key == GLFW.GLFW_KEY_DOWN || key == GLFW.GLFW_KEY_LEFT) changeLayer(-1);
        else return super.keyPressed(key, scan, mods);
        return true;
    }

    @Override public void render(GuiGraphics g, int x, int y, float tick) {
        super.render(g, x, y, tick);
        int mx = x - left, my = y - top;
        g.pose().pushPose();
        g.pose().translate(left, top, 0);
        g.fill(0, 0, W, H, 0xFF192129);
        g.renderOutline(0, 0, W, H, 0xFF87969E);
        g.fill(2, 2, W - 2, 21, 0xFF35414A);
        g.fill(5, 6, 7, 17, accent);
        line(g, title, 11, 8, 146, INK);
        line(g, label("size", layout.sizeX(), layout.sizeZ(), layout.sizeY()), 162, 8, 116, accent);
        g.drawCenteredString(font, "x", W - 13, 7, mx >= W - 22 && my < 20 ? accent : INK);
        if (layer == 1) line(g, label("bay_swap"), 10, 25, W - 20, 0xFFFFCE63);
        else line(g, label("place"), 10, 25, W - 20, MUTED);
        line(g, label("materials"), 176, 41, 121, accent);
        line(g, label("select"), 176, 181, 121, MUTED);
        line(g, label("dismantle"), 176, 195, 121, MUTED);
        line(g, label("redstone"), 176, 209, 121, MUTED);
        var hover = materialAt(mx, my);
        var active = hover == null ? selection : hover;
        List<Component> tip = new ArrayList<>();
        for (int i = 0; i < materials.size(); i++) {
            var m = materials.get(i);
            int sy = 57 + i * 20;
            g.fill(174, sy, W - 7, sy + 19, m == active ? 0xFF455767 : 0xFF2C3740);
            if (m == selection) g.fill(174, sy, 176, sy + 19, accent);
            g.renderItem(m.stack(), 178, sy + 1);
            line(g, m.stack().getHoverName(), 196, sy + 1, 100, INK);
            line(g, Component.literal(m.layers()[layer] + " / " + m.total()), 196, sy + 10, 100, accent);
            if (m == hover) tip.add(m.stack().getHoverName());
        }
        int cell = GRID / Math.max(layout.sizeX(), layout.sizeZ());
        int sx = 10 + (GRID - cell * layout.sizeX()) / 2, sy = 39 + (GRID - cell * layout.sizeZ()) / 2;
        for (int z = 0; z < layout.sizeZ(); z++) {
            for (int col = 0; col < layout.sizeX(); col++) {
                int px = sx + col * cell, py = sy + z * cell;
                var pos = new BlockPos(col, layer, z);
                var m = cells.get(pos);
                g.fill(px, py, px + cell - 1, py + cell - 1, m == null ? 0xFF26313B :
                        m == active ? 0xFF377F88 : 0xFF455361);
                var role = layout.getVisualRole(pos);
                if (m != null && (active == null || m == active)) {
                    g.pose().pushPose();
                    g.pose().translate(px, py, 0);
                    g.pose().scale((cell - 1) / 16f, (cell - 1) / 16f, 1);
                    g.renderItem(m.stack(), 0, 0);
                    g.pose().popPose();
                    if (role != CtcPartVisualRole.NONE) g.renderOutline(px, py, cell, cell, accent);
                }
                boolean bay = m != null && AdvancedSocket.isBay(layout, pos);
                if (bay) g.renderOutline(px, py, cell, cell, 0xFFFFCE63);
                if (mx >= px && mx < px + cell && my >= py && my < py + cell) {
                    g.renderOutline(px, py, cell, cell, INK);
                    tip.add(m == null ? label("air") : m.stack().getHoverName());
                    if (bay) {
                        tip.add(label("bay").copy().withStyle(ChatFormatting.GOLD));
                        tip.add(label("bay_swap"));
                        tip.add(label("bay_port").copy().withStyle(ChatFormatting.AQUA));
                        tip.add(label("bay_module").copy().withStyle(ChatFormatting.AQUA));
                        tip.add(label("bay_reset").copy().withStyle(ChatFormatting.GRAY));
                    }
                    if (role != CtcPartVisualRole.NONE) {
                        var face = layout.getVisualFacing(pos);
                        tip.add(label("port." + role.getLangSuffix()).copy().withStyle(ChatFormatting.AQUA)
                                .append(" / ").append(label("face." + face.getName())));
                    }
                    var d = pos.subtract(layout.triggerPos());
                    tip.add(label("offset", d.getX(), d.getY(), -d.getZ()));
                }
            }
        }
        g.drawCenteredString(font, label("front"), 87, 196, accent);
        for (int px : new int[]{10, 141}) {
            boolean over = mx >= px && mx < px + 23 && my >= 208 && my < 224;
            g.fill(px, 208, px + 23, 224, over ? 0xFF466775 : 0xFF35414A);
            g.drawCenteredString(font, px == 10 ? "<" : ">", px + 11, 212, INK);
        }
        g.drawCenteredString(font, label("layer", layer + 1, layout.sizeY()), 87, 212, INK);
        g.pose().popPose();
        if (!tip.isEmpty()) g.renderComponentTooltip(font, tip, x, y);
    }

    private void line(GuiGraphics g, Component text, int x, int y, int maxWidth, int color) {
        float scale = Math.min(1f, (float) maxWidth / Math.max(1, font.width(text)));
        g.pose().pushPose();
        g.pose().translate(x, y + (1 - scale) * 4, 0);
        g.pose().scale(scale, scale, 1);
        g.drawString(font, text, 0, 0, color, false);
        g.pose().popPose();
    }
}
