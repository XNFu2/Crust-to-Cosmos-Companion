package com.xnfu.crust_to_cosmos.mixin.client;

import com.llamalad7.mixinextras.sugar.Local;
import com.xnfu.crust_to_cosmos.compat.xaero.worldmap.IgVeinChunkHighlighter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xaero.map.WorldMapSession;
import xaero.map.highlight.HighlighterRegistry;

/**
 * Registers the IG Vein 3x3 chunk footprint highlighter before Xaero seals its HighlighterRegistry.
 */
@Mixin(value = WorldMapSession.class, remap = false)
public abstract class XaeroWorldMapSessionMixin {

    @Inject(
            method = "init",
            at = @At(
                    value = "INVOKE",
                    target = "Lxaero/map/highlight/HighlighterRegistry;end()V"
            )
    )
    private void ctc$registerIgVeinHighlighter(
            CallbackInfo ci,
            @Local HighlighterRegistry registry
    ) {
        if (registry != null) {
            registry.register(new IgVeinChunkHighlighter());
        }
    }
}
