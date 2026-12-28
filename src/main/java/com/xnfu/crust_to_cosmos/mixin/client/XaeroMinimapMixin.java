package com.xnfu.crust_to_cosmos.mixin.client;

import com.xnfu.crust_to_cosmos.compat.xaero.minimap.IgVeinMinimapRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xaero.hud.minimap.Minimap;
import xaero.hud.minimap.element.render.over.MinimapElementOverMapRendererHandler;

/**
 * Registers the IG Vein OVER_MINIMAP icon renderer when Xaero's Minimap initializes.
 */
@Mixin(value = Minimap.class, remap = false)
public abstract class XaeroMinimapMixin {

    @Shadow
    public abstract MinimapElementOverMapRendererHandler getOverMapRendererHandler();

    @Inject(method = "<init>", at = @At("RETURN"))
    private void ctc$registerIgVeinMinimapRenderer(CallbackInfo ci) {
        MinimapElementOverMapRendererHandler handler = this.getOverMapRendererHandler();
        if (handler != null) {
            handler.add(IgVeinMinimapRenderer.create());
        }
    }
}
