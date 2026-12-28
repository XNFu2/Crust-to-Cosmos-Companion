package com.xnfu.crust_to_cosmos.compat.xaero.worldmap;

import com.xnfu.crust_to_cosmos.compat.xaero.ClientVeinCache;
import com.xnfu.crust_to_cosmos.feature.veinmap.DiscoveredVein;
import xaero.map.element.render.ElementRenderLocation;
import xaero.map.element.render.ElementRenderProvider;

import java.util.Collections;
import java.util.Iterator;

/**
 * Lazy iterator over filtered veins in the currently viewed World Map dimension.
 */
public final class IgVeinWorldMapProvider extends ElementRenderProvider<DiscoveredVein, IgVeinRenderContext> {
    private Iterator<DiscoveredVein> iterator = Collections.emptyIterator();

    @Override
    public void begin(ElementRenderLocation location, IgVeinRenderContext context) {
        if (context == null || context.mapDimension == null || !ClientVeinCache.isShowOverlay()) {
            iterator = Collections.emptyIterator();
            return;
        }
        iterator = ClientVeinCache.getFilteredInDimension(context.mapDimension).iterator();
    }

    @Override
    public boolean hasNext(ElementRenderLocation location, IgVeinRenderContext context) {
        return iterator.hasNext();
    }

    @Override
    public DiscoveredVein getNext(ElementRenderLocation location, IgVeinRenderContext context) {
        return iterator.next();
    }

    @Override
    public void end(ElementRenderLocation location, IgVeinRenderContext context) {
        iterator = Collections.emptyIterator();
    }
}
