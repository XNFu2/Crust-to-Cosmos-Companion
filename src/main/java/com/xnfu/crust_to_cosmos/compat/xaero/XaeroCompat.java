package com.xnfu.crust_to_cosmos.compat.xaero;

import com.mojang.blaze3d.platform.InputConstants;
import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import com.xnfu.crust_to_cosmos.core.config.CtcClientConfig;
import com.xnfu.crust_to_cosmos.core.network.ModNetwork;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.event.config.ModConfigEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;
import xaero.map.MapProcessor;
import xaero.map.WorldMapSession;
import xaero.map.highlight.DimensionHighlighterHandler;
import xaero.map.mods.SupportMods;
import xaero.map.world.MapDimension;
import xaero.map.world.MapWorld;

/**
 * Client-only Xaero integration bootstrap, keybinding registration,
 * config reload syncing, and highlight cache invalidation bridge.
 */
public final class XaeroCompat {
    public static final String WORLD_MAP_MOD_ID = "xaeroworldmap";
    public static final String MINIMAP_MOD_ID = "xaerominimap";

    private static KeyMapping toggleOverlayKey;

    private XaeroCompat() {
    }

    public static boolean isWorldMapLoaded() {
        return ModList.get().isLoaded(WORLD_MAP_MOD_ID);
    }

    public static boolean isMinimapLoaded() {
        return ModList.get().isLoaded(MINIMAP_MOD_ID);
    }

    public static void initClient(IEventBus modEventBus) {
        ModNetwork.setClientHandlers(
                ClientVeinCache::applyFullSync,
                ClientVeinCache::applyUpsert,
                ClientVeinCache::applyRemove,
                ClientVeinCache::applyClearDimension
        );

        modEventBus.addListener(XaeroCompat::onConfigReloading);
        NeoForge.EVENT_BUS.addListener(XaeroCompat::onClientLoggingOut);

        if (isWorldMapLoaded() || isMinimapLoaded()) {
            modEventBus.addListener(XaeroCompat::onRegisterKeyMappings);
            NeoForge.EVENT_BUS.addListener(XaeroCompat::onClientTick);
        }
    }

    private static void onConfigReloading(ModConfigEvent.Reloading event) {
        if (event.getConfig() != null && event.getConfig().getSpec() == CtcClientConfig.SPEC) {
            ClientVeinCache.reloadFromConfig();
        }
    }

    private static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        toggleOverlayKey = new KeyMapping(
                "key.crust_to_cosmos.toggle_vein_overlay",
                InputConstants.Type.KEYSYM,
                GLFW.GLFW_KEY_UNKNOWN,
                "key.categories.crust_to_cosmos"
        );
        event.register(toggleOverlayKey);
    }

    private static void onClientTick(ClientTickEvent.Post event) {
        if (toggleOverlayKey == null) {
            return;
        }
        while (toggleOverlayKey.consumeClick()) {
            boolean enabled = ClientVeinCache.toggleOverlay();
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) {
                mc.player.displayClientMessage(
                        Component.translatable(
                                enabled
                                        ? "message.crust_to_cosmos.veinmap.overlay_enabled"
                                        : "message.crust_to_cosmos.veinmap.overlay_disabled"
                        ),
                        true
                );
            }
        }
    }

    private static void onClientLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        ClientVeinCache.clearAll();
    }

    /**
     * Notifies Xaero's World Map (and Minimap via SupportMods) to invalidate cached highlight hashes
     * so newly discovered/filtered 3x3 chunk footprints repaint immediately.
     */
    public static void refreshHighlights(ResourceLocation dimension) {
        if (!isWorldMapLoaded()) {
            return;
        }
        try {
            WorldMapRefreshBridge.clearHighlightCaches(dimension);
        } catch (Throwable t) {
            CrustToCosmosCompanion.LOGGER.debug("[CTC VeinMap] Skipping Xaero highlight cache refresh: {}", t.getMessage());
        }
    }

    private static final class WorldMapRefreshBridge {
        private static void clearHighlightCaches(ResourceLocation dimension) {
            WorldMapSession session = WorldMapSession.getCurrentSession();
            if (session == null || !session.isUsable()) {
                return;
            }
            MapProcessor processor = session.getMapProcessor();
            if (processor == null) {
                return;
            }
            MapWorld mapWorld = processor.getMapWorld();
            if (mapWorld == null) {
                return;
            }
            if (dimension != null) {
                ResourceKey<Level> dimKey = ResourceKey.create(Registries.DIMENSION, dimension);
                clearDimensionCache(mapWorld.getDimension(dimKey));
            } else {
                for (MapDimension mapDim : mapWorld.getDimensionsList()) {
                    clearDimensionCache(mapDim);
                }
            }
            if (SupportMods.minimap() && SupportMods.xaeroMinimap != null) {
                SupportMods.xaeroMinimap.onClearHighlightHashes();
            }
        }

        private static void clearDimensionCache(MapDimension mapDim) {
            if (mapDim == null) {
                return;
            }
            DimensionHighlighterHandler handler = mapDim.getHighlightHandler();
            if (handler != null) {
                handler.clearCachedHashes();
            }
            mapDim.onClearCachedHighlightHashes();
        }
    }
}
