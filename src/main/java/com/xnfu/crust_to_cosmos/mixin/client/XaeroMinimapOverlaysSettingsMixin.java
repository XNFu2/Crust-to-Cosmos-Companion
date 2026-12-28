package com.xnfu.crust_to_cosmos.mixin.client;

import com.xnfu.crust_to_cosmos.compat.xaero.minimap.XaeroMinimapOptions;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import xaero.common.gui.GuiMinimapOverlaysSettings;
import xaero.lib.client.gui.ISettingEntry;
import xaero.lib.client.gui.config.EditConfigScreen;
import xaero.lib.client.gui.config.context.IEditConfigScreenContext;
import xaero.lib.common.config.channel.ConfigChannel;

import java.util.Arrays;

/**
 * Adds native IG vein icon & footprint toggles directly into Xaero's Minimap Overlays Settings screen.
 */
@Mixin(value = GuiMinimapOverlaysSettings.class, remap = false)
public abstract class XaeroMinimapOverlaysSettingsMixin extends EditConfigScreen {

    private XaeroMinimapOverlaysSettingsMixin(
            Component title,
            Screen parent,
            Screen escape,
            IEditConfigScreenContext context,
            ConfigChannel channel
    ) {
        super(title, parent, escape, context, channel);
    }

    @Inject(method = "<init>", at = @At("TAIL"))
    private void ctc$addOverlayEntries(CallbackInfo ci) {
        int baseLen = this.entries.length;
        this.entries = Arrays.copyOf(this.entries, baseLen + 2);
        this.entries[baseLen] = this.optionEntry(XaeroMinimapOptions.IG_VEIN_MINIMAP_ICONS);
        this.entries[baseLen + 1] = this.optionEntry(XaeroMinimapOptions.IG_VEIN_MINIMAP_FOOTPRINT);
    }
}
