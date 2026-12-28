package com.xnfu.crust_to_cosmos.mixin.client;

import com.xnfu.crust_to_cosmos.compat.xaero.XaeroCompat;
import com.xnfu.crust_to_cosmos.compat.xaero.minimap.XaeroMinimapOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xaero.hud.config.channel.register.HudModConfigClientRegistryHandler;
import xaero.lib.client.config.listener.ClientConfigChangeListener;
import xaero.lib.client.config.option.ui.ConfigOptionUITypeManager;
import xaero.lib.client.config.option.ui.type.BuiltInConfigOptionUITypes;

/**
 * Registers toggle UI types and live refresh change listeners for CTC vein options in Xaero's Minimap settings.
 */
@Mixin(value = HudModConfigClientRegistryHandler.class, remap = false)
public abstract class XaeroMinimapConfigClientMixin {

    @Inject(method = "registerConfigOptionUITypes", at = @At("TAIL"))
    private void ctc$registerUITypes(ConfigOptionUITypeManager manager, CallbackInfo ci) {
        manager.registerUIType(XaeroMinimapOptions.IG_VEIN_MINIMAP_ICONS, BuiltInConfigOptionUITypes.TOGGLE);
        manager.registerUIType(XaeroMinimapOptions.IG_VEIN_MINIMAP_FOOTPRINT, BuiltInConfigOptionUITypes.TOGGLE);
    }

    @Inject(method = "registerClientOptionChangeHandlers", at = @At("TAIL"))
    private void ctc$registerChangeHandlers(ClientConfigChangeListener listener, CallbackInfo ci) {
        listener.register(XaeroMinimapOptions.IG_VEIN_MINIMAP_ICONS, cfg -> XaeroCompat.refreshHighlights(null));
        listener.register(XaeroMinimapOptions.IG_VEIN_MINIMAP_FOOTPRINT, cfg -> XaeroCompat.refreshHighlights(null));
    }
}
