package com.xnfu.crust_to_cosmos.mixin;

import com.xnfu.crust_to_cosmos.compat.xaero.minimap.XaeroMinimapOptions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xaero.hud.common.config.channel.register.HudModConfigCommonRegistryHandler;
import xaero.lib.common.config.option.ConfigOptionManager;

/**
 * Registers Crust to Cosmos vein options into Xaero's Minimap config channel.
 */
@Mixin(value = HudModConfigCommonRegistryHandler.class, remap = false)
public abstract class XaeroMinimapConfigCommonMixin {

    @Inject(method = "registerProfiledOptions", at = @At("TAIL"))
    private void ctc$registerOptions(ConfigOptionManager manager, CallbackInfo ci) {
        XaeroMinimapOptions.register(manager);
    }
}
