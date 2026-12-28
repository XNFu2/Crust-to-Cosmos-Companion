package com.xnfu.crust_to_cosmos.compat.xaero.minimap;

import com.xnfu.crust_to_cosmos.compat.xaero.ClientVeinCache;
import com.xnfu.crust_to_cosmos.feature.veinmap.DiscoveredVein;
import xaero.hud.minimap.element.render.MinimapElementRenderLocation;
import xaero.hud.minimap.element.render.MinimapElementRenderProvider;

import java.util.Collections;
import java.util.Iterator;

/**
 * Lazy iterator over filtered veins in the current minimap dimension.
 */
public final class IgVeinMinimapProvider extends MinimapElementRenderProvider<DiscoveredVein, IgVeinMinimapRenderContext> {
    private Iterator<DiscoveredVein> iterator = Collections.emptyIterator();

    @Override
    public void begin(MinimapElementRenderLocation location, IgVeinMinimapRenderContext context) {
        if (context == null || context.mapDimension == null || !ClientVeinCache.isShowOverlay()) {
            iterator = Collections.emptyIterator();
            return;
        }
        iterator = ClientVeinCache.getFilteredInDimension(context.mapDimension).iterator();
    }

    @Override
    public boolean hasNext(MinimapElementRenderLocation location, IgVeinMinimapRenderContext context) {
        return iterator.hasNext();
    }

    @Override
    public DiscoveredVein getNext(MinimapElementRenderLocation location, IgVeinMinimapRenderContext context) {
        return iterator.next();
    }

    @Override
    public void end(MinimapElementRenderLocation location, IgVeinMinimapRenderContext context) {
        iterator = Collections.emptyIterator();
    }
}
