package com.xnfu.crust_to_cosmos.compat.xaero.worldmap;

import net.minecraft.resources.ResourceLocation;

/**
 * Per-frame mutable render context reused across world map element rendering (zero per-frame GC).
 */
public final class IgVeinRenderContext {
    public ResourceLocation mapDimension;
    public double scale = 1.0D;
    public double labelMinScale = 2.0D;
}
