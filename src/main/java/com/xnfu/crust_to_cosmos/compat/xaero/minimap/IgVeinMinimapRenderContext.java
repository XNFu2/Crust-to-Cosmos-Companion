package com.xnfu.crust_to_cosmos.compat.xaero.minimap;

import net.minecraft.resources.ResourceLocation;

/**
 * Per-frame mutable render context reused across minimap element rendering.
 */
public final class IgVeinMinimapRenderContext {
    public ResourceLocation mapDimension;
    public double playerX;
    public double playerZ;
    public double maxDistanceSq;
    public float iconScale = 0.75F;
}
