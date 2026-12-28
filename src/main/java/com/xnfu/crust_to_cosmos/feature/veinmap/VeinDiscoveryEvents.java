package com.xnfu.crust_to_cosmos.feature.veinmap;

import com.xnfu.crust_to_cosmos.compat.ie.IeCompat;
import com.xnfu.crust_to_cosmos.compat.ig.IgCompat;
import com.xnfu.crust_to_cosmos.compat.ip.IpCompat;
import com.xnfu.crust_to_cosmos.core.config.CtcServerConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import java.util.List;
import java.util.Optional;

/**
 * Server/common Forge event listeners for IG vein, IE virtual vein, and IP fluid reservoir discovery.
 * Contains zero client or Xaero references.
 */
public final class VeinDiscoveryEvents {
    private VeinDiscoveryEvents() {
    }

    public static void register(IEventBus forgeBus) {
        forgeBus.addListener(VeinDiscoveryEvents::onBlockBreak);
        forgeBus.addListener(VeinDiscoveryEvents::onRightClickBlock);
        forgeBus.addListener(VeinDiscoveryEvents::onRightClickItem);
        forgeBus.addListener(VeinDiscoveryEvents::onPlayerLoggedIn);
        forgeBus.addListener(VeinDiscoveryEvents::onPlayerChangedDimension);
        forgeBus.addListener(VeinDiscoveryEvents::onPlayerRespawn);
        forgeBus.addListener(VeinDiscoveryEvents::onServerStopping);
    }

    private static void onBlockBreak(BlockEvent.BreakEvent event) {
        if (event.isCanceled()) {
            return;
        }
        if (!(event.getPlayer() instanceof ServerPlayer player)) {
            return;
        }
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }
        if (!IgCompat.isLoaded() || !CtcServerConfig.DISCOVER_ON_MINE.get()) {
            return;
        }
        Optional<String> mineralOpt = IgCompat.extractMineralId(event.getState());
        if (mineralOpt.isEmpty()) {
            return;
        }
        VeinDiscoveryService.onBlockMined(player, level, event.getPos(), mineralOpt.get());
    }

    private static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.isCanceled() || event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }

        BlockPos clickedPos = event.getPos();
        ItemStack held = event.getItemStack();

        if (IgCompat.isLoaded() && CtcServerConfig.DISCOVER_ON_METAL_DETECTOR.get()) {
            int imported = VeinDiscoveryService.onMetalDetectorRead(player, level, clickedPos);
            if (imported > 0) {
                player.displayClientMessage(
                        Component.translatable("message.crust_to_cosmos.veinmap.detector_imported", imported),
                        true
                );
                return;
            }
        }

        if (IeCompat.isLoaded() && CtcServerConfig.DISCOVER_ON_CORE_SAMPLE.get()) {
            List<InspectedDeposit> drillVeins = IeCompat.extractSampleDrillVeins(level, clickedPos);
            if (!drillVeins.isEmpty()) {
                int recorded = VeinDiscoveryService.recordDeposits(player, level, drillVeins, DiscoverySource.CORE_SAMPLE);
                if (recorded > 0) {
                    player.displayClientMessage(
                            Component.translatable("message.crust_to_cosmos.veinmap.core_sample_recorded", recorded),
                            true
                    );
                    return;
                }
            }
            if (IeCompat.isCoreSampleItem(held)) {
                List<InspectedDeposit> sampleVeins = IeCompat.extractCoreSampleVeins(level, held);
                if (!sampleVeins.isEmpty()) {
                    int recorded = VeinDiscoveryService.recordDeposits(player, level, sampleVeins, DiscoverySource.CORE_SAMPLE);
                    if (recorded > 0) {
                        player.displayClientMessage(
                                Component.translatable("message.crust_to_cosmos.veinmap.core_sample_recorded", recorded),
                                true
                        );
                        return;
                    }
                }
            }
        }

        if (IgCompat.isLoaded()
                && CtcServerConfig.DISCOVER_ON_PROSPECTOR_TOOL.get()
                && IgCompat.isMineralTestingItem(held)) {
            int discovered = VeinDiscoveryService.onProspectorToolUsed(player, level, clickedPos);
            if (discovered > 0) {
                player.displayClientMessage(
                        Component.translatable("message.crust_to_cosmos.veinmap.prospector_recorded", discovered),
                        true
                );
            }
        }
    }

    private static void onRightClickItem(PlayerInteractEvent.RightClickItem event) {
        if (event.isCanceled() || event.getHand() != InteractionHand.MAIN_HAND) {
            return;
        }
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        if (!(event.getLevel() instanceof ServerLevel level)) {
            return;
        }

        ItemStack held = event.getItemStack();
        if (IeCompat.isLoaded()
                && CtcServerConfig.DISCOVER_ON_CORE_SAMPLE.get()
                && IeCompat.isCoreSampleItem(held)) {
            List<InspectedDeposit> sampleVeins = IeCompat.extractCoreSampleVeins(level, held);
            if (!sampleVeins.isEmpty()) {
                int recorded = VeinDiscoveryService.recordDeposits(player, level, sampleVeins, DiscoverySource.CORE_SAMPLE);
                if (recorded > 0) {
                    player.displayClientMessage(
                            Component.translatable("message.crust_to_cosmos.veinmap.core_sample_recorded", recorded),
                            true
                    );
                }
            }
            return;
        }

        if (IpCompat.isLoaded()
                && CtcServerConfig.DISCOVER_ON_SEISMIC_SURVEY.get()
                && IpCompat.isSurveyResultItem(held)) {
            List<InspectedDeposit> reservoirs = IpCompat.extractSurveyResultReservoirs(level, held);
            if (!reservoirs.isEmpty()) {
                int recorded = VeinDiscoveryService.recordDeposits(player, level, reservoirs, DiscoverySource.SEISMIC_SURVEY);
                if (recorded > 0) {
                    player.displayClientMessage(
                            Component.translatable("message.crust_to_cosmos.veinmap.seismic_recorded", recorded),
                            true
                    );
                }
            }
        }
    }

    private static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            VeinDiscoveryService.syncAllToPlayer(player);
        }
    }

    private static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            VeinDiscoveryService.syncAllToPlayer(player);
        }
    }

    private static void onPlayerRespawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            VeinDiscoveryService.syncAllToPlayer(player);
        }
    }

    private static void onServerStopping(ServerStoppingEvent event) {
        VeinDiscoveryService.clearRuntimeCaches();
    }
}
