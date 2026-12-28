package com.xnfu.crust_to_cosmos.compat.xaero.minimap;

import com.xnfu.crust_to_cosmos.compat.ig.IgCompat;
import com.xnfu.crust_to_cosmos.compat.xaero.ClientVeinCache;
import com.xnfu.crust_to_cosmos.feature.veinmap.DiscoveredVein;
import net.minecraft.client.Minecraft;
import xaero.hud.minimap.element.render.MinimapElementReader;
import xaero.hud.minimap.element.render.MinimapElementRenderLocation;

/**
 * Minimap element reader with horizontal distance culling and compact bounds.
 */
public final class IgVeinMinimapReader extends MinimapElementReader<DiscoveredVein, IgVeinMinimapRenderContext> {
    @Override
    public boolean isHidden(DiscoveredVein element, IgVeinMinimapRenderContext context) {
        if (element == null || context == null || !ClientVeinCache.isShowOverlay() || !ClientVeinCache.matchesFilter(element)) {
            return true;
        }
        double dx = (element.centerPos().getX() + 0.5D) - context.playerX;
        double dz = (element.centerPos().getZ() + 0.5D) - context.playerZ;
        return (dx * dx + dz * dz) > context.maxDistanceSq;
    }

    @Override
    public double getRenderX(DiscoveredVein element, IgVeinMinimapRenderContext context, float partialTicks) {
        return element.centerPos().getX() + 0.5D;
    }

    @Override
    public double getRenderY(DiscoveredVein element, IgVeinMinimapRenderContext context, float partialTicks) {
        return element.centerPos().getY() + 0.5D;
    }

    @Override
    public double getRenderZ(DiscoveredVein element, IgVeinMinimapRenderContext context, float partialTicks) {
        return element.centerPos().getZ() + 0.5D;
    }

    @Override
    public int getInteractionBoxLeft(DiscoveredVein element, IgVeinMinimapRenderContext context, float partialTicks) {
        return -8;
    }

    @Override
    public int getInteractionBoxRight(DiscoveredVein element, IgVeinMinimapRenderContext context, float partialTicks) {
        return 8;
    }

    @Override
    public int getInteractionBoxTop(DiscoveredVein element, IgVeinMinimapRenderContext context, float partialTicks) {
        return -8;
    }

    @Override
    public int getInteractionBoxBottom(DiscoveredVein element, IgVeinMinimapRenderContext context, float partialTicks) {
        return 8;
    }

    @Override
    public int getRenderBoxLeft(DiscoveredVein element, IgVeinMinimapRenderContext context, float partialTicks) {
        return -10;
    }

    @Override
    public int getRenderBoxRight(DiscoveredVein element, IgVeinMinimapRenderContext context, float partialTicks) {
        return 10;
    }

    @Override
    public int getRenderBoxTop(DiscoveredVein element, IgVeinMinimapRenderContext context, float partialTicks) {
        return -10;
    }

    @Override
    public int getRenderBoxBottom(DiscoveredVein element, IgVeinMinimapRenderContext context, float partialTicks) {
        return 10;
    }

    @Override
    public int getLeftSideLength(DiscoveredVein element, Minecraft mc) {
        return 0;
    }

    @Override
    public String getMenuName(DiscoveredVein element) {
        return IgCompat.getMineralDisplayName(element.key().mineralId()).getString();
    }

    @Override
    public String getFilterName(DiscoveredVein element) {
        return getMenuName(element);
    }

    @Override
    public int getMenuTextFillLeftPadding(DiscoveredVein element) {
        return 0;
    }

    @Override
    public int getRightClickTitleBackgroundColor(DiscoveredVein element) {
        return 0xFF000000 | (IgCompat.getCachedThemeColor(element.key().mineralId()) & 0xFFFFFF);
    }

    @Override
    public boolean shouldScaleBoxWithOptionalScale() {
        return true;
    }

    @Override
    public boolean isInteractable(MinimapElementRenderLocation location, DiscoveredVein element) {
        return false;
    }
}
