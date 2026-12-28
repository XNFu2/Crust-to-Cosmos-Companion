package com.xnfu.crust_to_cosmos.compat.xaero.worldmap;

import com.xnfu.crust_to_cosmos.compat.veinmap.VeinDisplayHelper;
import com.xnfu.crust_to_cosmos.compat.xaero.ClientVeinCache;
import com.xnfu.crust_to_cosmos.feature.veinmap.VeinCategory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;

/**
 * Lightweight collapsible filter panel hosted inside Xaero's GuiMap.
 * Supports multi-select toggles for IG physical veins, IE virtual veins, and IP fluid reservoirs,
 * plus a single master toggle to show/hide all deposits at once.
 */
public final class IgVeinFilterOverlay {
    private static final int PANEL_WIDTH = 186;
    private static final int PANEL_HEIGHT = 182;
    private static final int PADDING = 8;

    private boolean open = false;
    private int panelX;
    private int panelY;

    private EditBox searchBox;
    private Button toggleAllBtn;
    private Button toggleIgBtn;
    private Button toggleIeBtn;
    private Button toggleIpBtn;
    private Button toggleHideDepletedBtn;
    private Button toggleFootprintBtn;
    private Button clearFilterBtn;

    public boolean isOpen() {
        return open;
    }

    public void toggleOpen() {
        open = !open;
        if (searchBox != null) {
            searchBox.setFocused(open);
        }
    }

    public void close() {
        open = false;
        if (searchBox != null) {
            searchBox.setFocused(false);
        }
    }

    public void init(int screenWidth, int anchorRightX, int anchorTopY) {
        Font font = Minecraft.getInstance().font;
        this.panelX = Math.max(8, Math.min(screenWidth - PANEL_WIDTH - 8, anchorRightX - PANEL_WIDTH));
        this.panelY = anchorTopY;

        int innerX = panelX + PADDING;
        int innerW = PANEL_WIDTH - PADDING * 2;
        int y = panelY + 22;

        searchBox = new EditBox(
                font,
                innerX,
                y,
                innerW,
                16,
                Component.translatable("veinmap.crust_to_cosmos.ui.search_placeholder")
        );
        searchBox.setMaxLength(64);
        searchBox.setHint(Component.translatable("veinmap.crust_to_cosmos.ui.search_placeholder"));
        searchBox.setValue(ClientVeinCache.getSearchText());
        searchBox.setResponder(ClientVeinCache::setSearchText);
        y += 22;

        // Master all-display toggle
        toggleAllBtn = Button.builder(Component.empty(), b -> {
            ClientVeinCache.toggleAllCategories();
            refreshButtonLabels();
        }).bounds(innerX, y, innerW, 18).build();
        y += 22;

        // Multi-select category row (allow any simultaneous combination)
        int gap = 3;
        int colW = (innerW - gap * 2) / 3;
        toggleIgBtn = Button.builder(Component.empty(), b -> {
            ClientVeinCache.toggleCategory(VeinCategory.IG_ORE);
            refreshButtonLabels();
        }).bounds(innerX, y, colW, 18).build();
        toggleIeBtn = Button.builder(Component.empty(), b -> {
            ClientVeinCache.toggleCategory(VeinCategory.IE_MINERAL);
            refreshButtonLabels();
        }).bounds(innerX + colW + gap, y, colW, 18).build();
        toggleIpBtn = Button.builder(Component.empty(), b -> {
            ClientVeinCache.toggleCategory(VeinCategory.IP_RESERVOIR);
            refreshButtonLabels();
        }).bounds(innerX + (colW + gap) * 2, y, innerW - (colW + gap) * 2, 18).build();
        y += 22;

        toggleHideDepletedBtn = Button.builder(Component.empty(), b -> {
            ClientVeinCache.setHideDepleted(!ClientVeinCache.isHideDepleted());
            refreshButtonLabels();
        }).bounds(innerX, y, innerW, 18).build();
        y += 22;

        toggleFootprintBtn = Button.builder(Component.empty(), b -> {
            ClientVeinCache.setShowFootprint(!ClientVeinCache.isShowFootprint());
            refreshButtonLabels();
        }).bounds(innerX, y, innerW, 18).build();
        y += 22;

        clearFilterBtn = Button.builder(
                Component.translatable("veinmap.crust_to_cosmos.ui.clear_filters"),
                b -> {
                    ClientVeinCache.clearFilters();
                    if (searchBox != null) {
                        searchBox.setValue("");
                    }
                    refreshButtonLabels();
                }
        ).bounds(innerX, y, innerW, 18).build();

        refreshButtonLabels();
    }

    public void refreshButtonLabels() {
        if (toggleAllBtn != null) {
            String key;
            if (ClientVeinCache.isAllCategoriesEnabled()) {
                key = "veinmap.crust_to_cosmos.ui.all_on";
            } else if (ClientVeinCache.isAnyCategoryEnabled()) {
                key = "veinmap.crust_to_cosmos.ui.all_partial";
            } else {
                key = "veinmap.crust_to_cosmos.ui.all_off";
            }
            toggleAllBtn.setMessage(Component.translatable(key));
        }
        boolean overlayOn = ClientVeinCache.isShowOverlay();
        updateCategoryButton(toggleIgBtn, VeinCategory.IG_ORE, overlayOn && ClientVeinCache.isCategoryEnabled(VeinCategory.IG_ORE));
        updateCategoryButton(toggleIeBtn, VeinCategory.IE_MINERAL, overlayOn && ClientVeinCache.isCategoryEnabled(VeinCategory.IE_MINERAL));
        updateCategoryButton(toggleIpBtn, VeinCategory.IP_RESERVOIR, overlayOn && ClientVeinCache.isCategoryEnabled(VeinCategory.IP_RESERVOIR));

        if (toggleHideDepletedBtn != null) {
            toggleHideDepletedBtn.setMessage(Component.translatable(
                    ClientVeinCache.isHideDepleted()
                            ? "veinmap.crust_to_cosmos.ui.hide_depleted_on"
                            : "veinmap.crust_to_cosmos.ui.hide_depleted_off"
            ));
        }
        if (toggleFootprintBtn != null) {
            toggleFootprintBtn.setMessage(Component.translatable(
                    ClientVeinCache.isShowFootprint()
                            ? "veinmap.crust_to_cosmos.ui.footprint_on"
                            : "veinmap.crust_to_cosmos.ui.footprint_off"
            ));
        }
    }

    private static void updateCategoryButton(Button button, VeinCategory category, boolean active) {
        if (button == null) {
            return;
        }
        String shortLabel = Component.translatable(category.getShortTranslationKey()).getString();
        button.setMessage(Component.literal((active ? "✓ " : "✕ ") + shortLabel));
    }

    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTicks, ResourceLocation activeDimension) {
        if (!open) {
            return;
        }
        refreshButtonLabels();
        Font font = Minecraft.getInstance().font;

        guiGraphics.pose().pushPose();
        guiGraphics.pose().translate(0.0F, 0.0F, 350.0F);

        // Panel background + crisp border
        guiGraphics.fill(panelX - 1, panelY - 1, panelX + PANEL_WIDTH + 1, panelY + PANEL_HEIGHT + 1, 0xFF4A5568);
        guiGraphics.fill(panelX, panelY, panelX + PANEL_WIDTH, panelY + PANEL_HEIGHT, 0xEE141820);

        // Header title + count
        Component title = Component.translatable("veinmap.crust_to_cosmos.ui.panel_title");
        guiGraphics.drawString(font, title, panelX + PADDING, panelY + 7, 0xFFFFD54F, true);

        int total = ClientVeinCache.getTotalCountInDimension(activeDimension);
        int shown = ClientVeinCache.getFilteredCountInDimension(activeDimension);
        Component countComp = Component.translatable("veinmap.crust_to_cosmos.ui.count", shown, total);
        int countWidth = font.width(countComp);
        guiGraphics.drawString(font, countComp, panelX + PANEL_WIDTH - PADDING - countWidth, panelY + 7, 0xFFB0BEC5, false);

        if (searchBox != null) {
            searchBox.render(guiGraphics, mouseX, mouseY, partialTicks);
        }
        if (toggleAllBtn != null) {
            toggleAllBtn.render(guiGraphics, mouseX, mouseY, partialTicks);
        }
        boolean overlayOn = ClientVeinCache.isShowOverlay();
        renderCategoryBtn(guiGraphics, toggleIgBtn, VeinCategory.IG_ORE, overlayOn, mouseX, mouseY, partialTicks);
        renderCategoryBtn(guiGraphics, toggleIeBtn, VeinCategory.IE_MINERAL, overlayOn, mouseX, mouseY, partialTicks);
        renderCategoryBtn(guiGraphics, toggleIpBtn, VeinCategory.IP_RESERVOIR, overlayOn, mouseX, mouseY, partialTicks);

        if (toggleHideDepletedBtn != null) {
            toggleHideDepletedBtn.render(guiGraphics, mouseX, mouseY, partialTicks);
        }
        if (toggleFootprintBtn != null) {
            toggleFootprintBtn.render(guiGraphics, mouseX, mouseY, partialTicks);
        }
        if (clearFilterBtn != null) {
            clearFilterBtn.render(guiGraphics, mouseX, mouseY, partialTicks);
        }

        // Pinned mineral indicator at bottom of panel
        String pinned = ClientVeinCache.getPinnedMineral();
        if (pinned != null && !pinned.isEmpty()) {
            Component pinnedLabel = Component.translatable("veinmap.crust_to_cosmos.ui.pinned", pinned);
            guiGraphics.drawString(font, pinnedLabel, panelX + PADDING, panelY + PANEL_HEIGHT - 13, 0xFF81D4FA, false);
        }

        guiGraphics.pose().popPose();
    }

    private static void renderCategoryBtn(
            GuiGraphics guiGraphics,
            Button btn,
            VeinCategory category,
            boolean overlayOn,
            int mouseX,
            int mouseY,
            float partialTicks
    ) {
        if (btn == null) {
            return;
        }
        btn.render(guiGraphics, mouseX, mouseY, partialTicks);
        boolean active = overlayOn && ClientVeinCache.isCategoryEnabled(category);
        int barColor = active ? VeinDisplayHelper.getCategoryAccentColor(category) : 0x66555E6B;
        guiGraphics.fill(
                btn.getX() + 1,
                btn.getY() + btn.getHeight() - 2,
                btn.getX() + btn.getWidth() - 1,
                btn.getY() + btn.getHeight(),
                barColor
        );
    }

    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (!open) {
            return false;
        }
        boolean inside = isMouseOver(mouseX, mouseY);
        if (searchBox != null) {
            boolean clickedSearch = searchBox.mouseClicked(mouseX, mouseY, button);
            searchBox.setFocused(clickedSearch);
            if (clickedSearch) {
                return true;
            }
        }
        if (toggleAllBtn != null && toggleAllBtn.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (toggleIgBtn != null && toggleIgBtn.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (toggleIeBtn != null && toggleIeBtn.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (toggleIpBtn != null && toggleIpBtn.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (toggleHideDepletedBtn != null && toggleHideDepletedBtn.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (toggleFootprintBtn != null && toggleFootprintBtn.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        if (clearFilterBtn != null && clearFilterBtn.mouseClicked(mouseX, mouseY, button)) {
            return true;
        }
        return inside;
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!open) {
            return false;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            close();
            return true;
        }
        if (searchBox != null && searchBox.isFocused()) {
            searchBox.keyPressed(keyCode, scanCode, modifiers);
            return true;
        }
        return false;
    }

    public boolean charTyped(char codePoint, int modifiers) {
        if (!open) {
            return false;
        }
        if (searchBox != null && searchBox.isFocused()) {
            return searchBox.charTyped(codePoint, modifiers);
        }
        return false;
    }

    public boolean isMouseOver(double mouseX, double mouseY) {
        return open
                && mouseX >= panelX && mouseX <= panelX + PANEL_WIDTH
                && mouseY >= panelY && mouseY <= panelY + PANEL_HEIGHT;
    }
}
