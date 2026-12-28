package com.xnfu.crust_to_cosmos.compat.xaero.minimap;

import com.xnfu.crust_to_cosmos.core.config.CtcClientConfig;
import net.minecraft.network.chat.Component;
import xaero.common.HudMod;
import xaero.lib.common.config.option.BooleanConfigOption;
import xaero.lib.common.config.option.ConfigOption;
import xaero.lib.common.config.option.ConfigOptionManager;

import java.util.ArrayList;
import java.util.List;

/**
 * Native Xaero's Minimap config options registered directly under Minimap Overlays Settings,
 * mirroring the pattern used by ftbxaerocompat.
 */
public final class XaeroMinimapOptions {
    private static final List<ConfigOption<?>> OPTIONS = new ArrayList<>();

    public static final BooleanConfigOption IG_VEIN_MINIMAP_ICONS = BooleanConfigOption.Builder.begin()
            .setId("crust_to_cosmos_minimap_vein_icons")
            .setDefaultValue(true)
            .setDisplayName(Component.translatable("gui.crust_to_cosmos.xaero.minimap_vein_icons"))
            .setTooltip(Component.translatable("gui.crust_to_cosmos.xaero.box.minimap_vein_icons"))
            .build(OPTIONS);

    public static final BooleanConfigOption IG_VEIN_MINIMAP_FOOTPRINT = BooleanConfigOption.Builder.begin()
            .setId("crust_to_cosmos_minimap_vein_footprint")
            .setDefaultValue(true)
            .setDisplayName(Component.translatable("gui.crust_to_cosmos.xaero.minimap_vein_footprint"))
            .setTooltip(Component.translatable("gui.crust_to_cosmos.xaero.box.minimap_vein_footprint"))
            .build(OPTIONS);

    private XaeroMinimapOptions() {
    }

    public static void register(ConfigOptionManager manager) {
        for (ConfigOption<?> option : OPTIONS) {
            manager.register(option);
        }
    }

    public static boolean isMinimapVeinIconsEnabled() {
        try {
            Boolean effective = HudMod.INSTANCE.getHudConfigs()
                    .getClientConfigManager()
                    .getEffective(IG_VEIN_MINIMAP_ICONS);
            return effective != null ? effective : CtcClientConfig.SHOW_ON_MINIMAP.get();
        } catch (Throwable ignored) {
            return CtcClientConfig.SHOW_ON_MINIMAP.get();
        }
    }

    public static boolean isMinimapVeinFootprintEnabled() {
        try {
            Boolean effective = HudMod.INSTANCE.getHudConfigs()
                    .getClientConfigManager()
                    .getEffective(IG_VEIN_MINIMAP_FOOTPRINT);
            return effective != null ? effective : CtcClientConfig.SHOW_CHUNK_FOOTPRINT.get();
        } catch (Throwable ignored) {
            return CtcClientConfig.SHOW_CHUNK_FOOTPRINT.get();
        }
    }
}
