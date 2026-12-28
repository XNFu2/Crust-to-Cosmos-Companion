package com.xnfu.crust_to_cosmos.compat.xaero.worldmap;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.xnfu.crust_to_cosmos.compat.veinmap.VeinDisplayHelper;
import com.xnfu.crust_to_cosmos.compat.xaero.ClientVeinCache;
import com.xnfu.crust_to_cosmos.core.config.CtcClientConfig;
import com.xnfu.crust_to_cosmos.feature.veinmap.DiscoveredVein;
import com.xnfu.crust_to_cosmos.feature.veinmap.VeinCategory;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemStack;
import xaero.map.element.render.ElementRenderInfo;
import xaero.map.element.render.ElementRenderLocation;
import xaero.map.element.render.ElementRenderer;
import xaero.map.graphics.renderer.multitexture.MultiTextureRenderTypeRendererProvider;

/**
 * Renders discovered IG ore veins, IE virtual mineral veins, and IP fluid reservoirs on Xaero's World Map:
 * bare Z-flattened item icon, subtle corner category pip for IE/IP, compact depleted corner X,
 * and readable 1.0F text label.
 */
public final class IgVeinWorldMapRenderer extends ElementRenderer<DiscoveredVein, IgVeinRenderContext, IgVeinWorldMapRenderer> {

    private IgVeinWorldMapRenderer(
            IgVeinRenderContext context,
            IgVeinWorldMapProvider provider,
            IgVeinWorldMapReader reader
    ) {
        super(context, provider, reader);
    }

    public static IgVeinWorldMapRenderer create() {
        return new IgVeinWorldMapRenderer(
                new IgVeinRenderContext(),
                new IgVeinWorldMapProvider(),
                new IgVeinWorldMapReader()
        );
    }

    @Override
    public int getOrder() {
        return 120;
    }

    @Override
    public boolean shouldBeDimScaled() {
        return false;
    }

    @Override
    public boolean shouldRender(ElementRenderLocation location, boolean shadow) {
        if (shadow || location != ElementRenderLocation.WORLD_MAP) {
            return false;
        }
        return CtcClientConfig.SHOW_ON_WORLD_MAP.get() && ClientVeinCache.isShowOverlay();
    }

    @Override
    public void preRender(
            ElementRenderInfo renderInfo,
            MultiBufferSource.BufferSource vanillaBufferSource,
            MultiTextureRenderTypeRendererProvider rendererProvider,
            boolean shadow
    ) {
        context.mapDimension = renderInfo.mapDimension != null ? renderInfo.mapDimension.location() : null;
        context.scale = renderInfo.scale;
        context.labelMinScale = CtcClientConfig.WORLD_MAP_LABEL_MIN_SCALE.get();
    }

    @Override
    public void postRender(
            ElementRenderInfo renderInfo,
            MultiBufferSource.BufferSource vanillaBufferSource,
            MultiTextureRenderTypeRendererProvider rendererProvider,
            boolean shadow
    ) {
        context.mapDimension = null;
        if (vanillaBufferSource != null) {
            vanillaBufferSource.endBatch();
        }
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
    }

    @Override
    public void renderElementShadow(
            DiscoveredVein element,
            boolean hovered,
            float optionalScale,
            double partialX,
            double partialY,
            ElementRenderInfo renderInfo,
            GuiGraphics guiGraphics,
            MultiBufferSource.BufferSource vanillaBufferSource,
            MultiTextureRenderTypeRendererProvider rendererProvider
    ) {
        // No separate shadow pass needed
    }

    private static float computeIconScale(double mapScale) {
        if (mapScale < 0.15D) {
            return 0.55F;
        }
        if (mapScale < 1.0D) {
            double t = (mapScale - 0.15D) / (1.0D - 0.15D);
            return (float) (0.55D + t * (0.95D - 0.55D));
        }
        if (mapScale < 6.0D) {
            double t = (mapScale - 1.0D) / (6.0D - 1.0D);
            return (float) (0.95D + t * (1.45D - 0.95D));
        }
        return 1.45F;
    }

    private static void drawDepletedCornerMark(GuiGraphics guiGraphics) {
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
    }

    private static void drawCategoryPip(GuiGraphics guiGraphics, VeinCategory category) {
        if (category == VeinCategory.IG_ORE) {
            return;
        }
        int color = VeinDisplayHelper.getCategoryAccentColor(category);
        guiGraphics.fill(-8, 4, -3, 9, 0xCC101218);
        guiGraphics.fill(-7, 5, -4, 8, color);
    }

    @Override
    public boolean renderElement(
            DiscoveredVein element,
            boolean hovered,
            double optionalDepth,
            float optionalScale,
            double partialX,
            double partialY,
            ElementRenderInfo renderInfo,
            GuiGraphics guiGraphics,
            MultiBufferSource.BufferSource vanillaBufferSource,
            MultiTextureRenderTypeRendererProvider rendererProvider
    ) {
        PoseStack pose = guiGraphics.pose();
        pose.pushPose();
        pose.translate(partialX, partialY, optionalDepth);

        float iconScale = computeIconScale(context.scale) * (hovered ? 1.15F : 1.0F);
        VeinCategory category = element.key().category();

        ItemStack icon = VeinDisplayHelper.getCachedIcon(element);
        pose.pushPose();
        pose.scale(iconScale, iconScale, 1.0F);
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
            drawCategoryPip(guiGraphics, category);
            pose.popPose();
        }

        if (element.depleted()) {
            pose.pushPose();
            pose.translate(0.0F, 0.0F, 2.0F);
            drawDepletedCornerMark(guiGraphics);
            pose.popPose();
        }
        pose.popPose();

        if (hovered || context.scale >= context.labelMinScale) {
            Font font = Minecraft.getInstance().font;
            String label = VeinDisplayHelper.getDisplayName(element).getString();
            int textWidth = font.width(label);
            int halfW = textWidth / 2;
            float labelY = Math.round(9.0F * iconScale) + 2.0F;
            pose.pushPose();
            pose.translate(0.0F, labelY, 3.0F);
            guiGraphics.fill(-halfW - 2, -1, halfW + 2, font.lineHeight + 1, 0x99101218);
            int textColor = element.depleted() ? 0xFFBBBBBB : 0xFFFFFFFF;
            guiGraphics.drawString(font, label, -halfW, 0, textColor, true);
            pose.popPose();
        }

        pose.popPose();
        return true;
    }
}
