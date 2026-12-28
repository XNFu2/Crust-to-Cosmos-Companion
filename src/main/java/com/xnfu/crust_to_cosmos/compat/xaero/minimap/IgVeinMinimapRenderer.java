package com.xnfu.crust_to_cosmos.compat.xaero.minimap;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.xnfu.crust_to_cosmos.compat.veinmap.VeinDisplayHelper;
import com.xnfu.crust_to_cosmos.compat.xaero.ClientVeinCache;
import com.xnfu.crust_to_cosmos.core.config.CtcClientConfig;
import com.xnfu.crust_to_cosmos.feature.veinmap.DiscoveredVein;
import com.xnfu.crust_to_cosmos.feature.veinmap.VeinCategory;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemStack;
import xaero.common.graphics.renderer.multitexture.MultiTextureRenderTypeRendererProvider;
import xaero.hud.minimap.element.render.MinimapElementRenderInfo;
import xaero.hud.minimap.element.render.MinimapElementRenderLocation;
import xaero.hud.minimap.element.render.MinimapElementRenderer;

/**
 * Renders compact discovered IG vein, IE virtual vein, and IP reservoir icons on Xaero's Minimap
 * OVER_MINIMAP layer with Z-flattened item rendering and clean OpenGL blend state restoration.
 */
public final class IgVeinMinimapRenderer extends MinimapElementRenderer<DiscoveredVein, IgVeinMinimapRenderContext> {

    private IgVeinMinimapRenderer(
            IgVeinMinimapReader reader,
            IgVeinMinimapProvider provider,
            IgVeinMinimapRenderContext context
    ) {
        super(reader, provider, context);
    }

    public static IgVeinMinimapRenderer create() {
        return new IgVeinMinimapRenderer(
                new IgVeinMinimapReader(),
                new IgVeinMinimapProvider(),
                new IgVeinMinimapRenderContext()
        );
    }

    @Override
    public int getOrder() {
        return 120;
    }

    @Override
    public boolean shouldRender(MinimapElementRenderLocation location) {
        return location == MinimapElementRenderLocation.OVER_MINIMAP
                && XaeroMinimapOptions.isMinimapVeinIconsEnabled()
                && ClientVeinCache.isShowOverlay();
    }

    @Override
    public void preRender(
            MinimapElementRenderInfo renderInfo,
            MultiBufferSource.BufferSource vanillaBufferSource,
            MultiTextureRenderTypeRendererProvider rendererProvider
    ) {
        context.mapDimension = renderInfo.mapDimension != null ? renderInfo.mapDimension.location() : null;
        if (renderInfo.renderEntityPos != null) {
            context.playerX = renderInfo.renderEntityPos.x;
            context.playerZ = renderInfo.renderEntityPos.z;
        }
        int maxDist = CtcClientConfig.MINIMAP_MAX_DISTANCE.get();
        context.maxDistanceSq = (double) maxDist * (double) maxDist;
        context.iconScale = CtcClientConfig.MINIMAP_ICON_SCALE.get().floatValue();
    }

    @Override
    public void postRender(
            MinimapElementRenderInfo renderInfo,
            MultiBufferSource.BufferSource vanillaBufferSource,
            MultiTextureRenderTypeRendererProvider rendererProvider
    ) {
        context.mapDimension = null;
        if (vanillaBufferSource != null) {
            vanillaBufferSource.endBatch();
        }
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
    }

    @Override
    public boolean renderElement(
            DiscoveredVein element,
            boolean highlit,
            boolean outOfBounds,
            double optionalDepth,
            float optionalScale,
            double partialX,
            double partialY,
            MinimapElementRenderInfo renderInfo,
            GuiGraphics guiGraphics,
            MultiBufferSource.BufferSource vanillaBufferSource
    ) {
        if (outOfBounds) {
            return false;
        }
        PoseStack pose = guiGraphics.pose();
        pose.pushPose();
        pose.translate(partialX, partialY, optionalDepth);

        float scale = context.iconScale;
        pose.scale(scale, scale, 1.0F);
        VeinCategory category = element.key().category();

        ItemStack icon = VeinDisplayHelper.getCachedIcon(element);
        pose.pushPose();
        pose.translate(0.0F, 0.0F, 0.5F);
        pose.scale(1.0F, 1.0F, 0.01F);
        guiGraphics.renderFakeItem(icon, -8, -8);
        guiGraphics.flush();
        pose.popPose();

        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();

        if (category != VeinCategory.IG_ORE) {
            pose.pushPose();
            pose.translate(0.0F, 0.0F, 1.8F);
            int color = VeinDisplayHelper.getCategoryAccentColor(category);
            guiGraphics.fill(-8, 4, -3, 9, 0xCC101218);
            guiGraphics.fill(-7, 5, -4, 8, color);
            pose.popPose();
        }

        if (element.depleted()) {
            pose.pushPose();
            pose.translate(0.0F, 0.0F, 2.0F);
            int ox = 5;
            int oy = 5;
            for (int d = -2; d <= 2; d++) {
                guiGraphics.fill(ox + d - 1, oy + d, ox + d + 2, oy + d + 1, 0xCC101010);
                guiGraphics.fill(ox + d - 1, oy - d, ox + d + 2, oy - d + 1, 0xCC101010);
            }
            for (int d = -2; d <= 2; d++) {
                guiGraphics.fill(ox + d, oy + d, ox + d + 1, oy + d + 1, 0xFFFF3B30);
                guiGraphics.fill(ox + d, oy - d, ox + d + 1, oy - d + 1, 0xFFFF3B30);
            }
            pose.popPose();
        }

        pose.popPose();
        return true;
    }
}
