package com.xnfu.crust_to_cosmos.mixin.client;

import com.xnfu.crust_to_cosmos.compat.xaero.minimap.IgVeinMinimapHighlighter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xaero.common.minimap.highlight.HighlighterRegistry;
import xaero.map.mods.SupportXaeroMinimap;

/**
 * Registers the IG Vein minimap chunk highlighter via WorldMap's SupportXaeroMinimap hook.
 */
@Mixin(value = SupportXaeroMinimap.class, remap = false)
public abstract class XaeroSupportMinimapMixin {

    @Inject(method = "registerMinimapHighlighters", at = @At("RETURN"))
    private void ctc$registerMinimapHighlighter(Object highlighterRegistry, CallbackInfo ci) {
        if (highlighterRegistry instanceof HighlighterRegistry registry) {
            registry.register(new IgVeinMinimapHighlighter());
        }
    }
}
