package com.xnfu.crust_to_cosmos.mixin.client;

import com.xnfu.crust_to_cosmos.compat.xaero.worldmap.IgVeinWorldMapRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import xaero.map.element.MapElementRenderHandler;

/**
 * Registers the IG Vein World Map element renderer right when Xaero builds its MapElementRenderHandler,
 * avoiding any mod-load ordering race conditions.
 */
@Mixin(value = MapElementRenderHandler.Builder.class, remap = false)
public abstract class XaeroMapElementHandlerMixin {

    @Inject(method = "build", at = @At("RETURN"))
    private void ctc$registerIgVeinRenderer(CallbackInfoReturnable<MapElementRenderHandler> cir) {
        MapElementRenderHandler handler = cir.getReturnValue();
        if (handler != null) {
            handler.add(IgVeinWorldMapRenderer.create());
        }
    }
}
