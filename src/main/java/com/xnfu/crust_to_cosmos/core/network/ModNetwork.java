package com.xnfu.crust_to_cosmos.core.network;

import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import com.xnfu.crust_to_cosmos.feature.advanced.AdvancedMenu;
import com.xnfu.crust_to_cosmos.feature.ieext.common.IeExtActionHandler;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.compiler.CompiledOreRoute;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.compiler.OreProcessorRecipeCache;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.menu.OreProcessorMenu;
import com.xnfu.crust_to_cosmos.feature.veinmap.DiscoveredVein;
import com.xnfu.crust_to_cosmos.feature.veinmap.VeinDiscoveryService;
import com.xnfu.crust_to_cosmos.feature.veinmap.VeinKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.List;
import java.util.function.Consumer;

/**
 * Registers all VeinMap S2C and C2S custom payloads.
 * Client receivers are wired via functional callbacks registered only on Dist.CLIENT,
 * keeping this class 100% free of client/Xaero imports.
 */
public final class ModNetwork {
    private static final String PROTOCOL_VERSION = "4";

    private static volatile Consumer<List<DiscoveredVein>> clientFullSyncHandler = veins -> {};
    private static volatile Consumer<List<DiscoveredVein>> clientUpsertHandler = veins -> {};
    private static volatile Consumer<VeinKey> clientRemoveSingleHandler = key -> {};
    private static volatile Consumer<ResourceLocation> clientClearDimensionHandler = dim -> {};
    private static volatile Consumer<OreProcessorSyncPayload> clientOreProcessorSyncHandler = p -> {};
    private static volatile Consumer<IeExtSyncPayload> clientIeExtSyncHandler = p -> {};

    private ModNetwork() {
    }

    public static void setOreProcessorSyncHandler(Consumer<OreProcessorSyncPayload> handler) {
        clientOreProcessorSyncHandler = handler != null ? handler : p -> {};
    }

    public static void setIeExtSyncHandler(Consumer<IeExtSyncPayload> handler) {
        clientIeExtSyncHandler = handler != null ? handler : p -> {};
    }

    public static void setClientHandlers(
            Consumer<List<DiscoveredVein>> onFullSync,
            Consumer<List<DiscoveredVein>> onUpsert,
            Consumer<VeinKey> onRemoveSingle,
            Consumer<ResourceLocation> onClearDimension
    ) {
        clientFullSyncHandler = onFullSync != null ? onFullSync : veins -> {};
        clientUpsertHandler = onUpsert != null ? onUpsert : veins -> {};
        clientRemoveSingleHandler = onRemoveSingle != null ? onRemoveSingle : key -> {};
        clientClearDimensionHandler = onClearDimension != null ? onClearDimension : dim -> {};
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(CrustToCosmosCompanion.MODID).versioned(PROTOCOL_VERSION);

        registrar.playToClient(
                VeinFullSyncPayload.TYPE,
                VeinFullSyncPayload.STREAM_CODEC,
                ModNetwork::handleFullSyncClient
        );
        registrar.playToClient(
                VeinUpsertPayload.TYPE,
                VeinUpsertPayload.STREAM_CODEC,
                ModNetwork::handleUpsertClient
        );
        registrar.playToClient(
                VeinRemovePayload.TYPE,
                VeinRemovePayload.STREAM_CODEC,
                ModNetwork::handleRemoveClient
        );

        registrar.playToServer(
                VeinSetDepletedPayload.TYPE,
                VeinSetDepletedPayload.STREAM_CODEC,
                ModNetwork::handleSetDepletedServer
        );
        registrar.playToServer(
                VeinDeletePayload.TYPE,
                VeinDeletePayload.STREAM_CODEC,
                ModNetwork::handleDeleteServer
        );

        // Ore Processor payloads
        registrar.playToClient(
                OreProcessorRoutesPayload.TYPE,
                OreProcessorRoutesPayload.STREAM_CODEC,
                ModNetwork::handleOreProcessorRoutesClient
        );
        registrar.playToClient(
                OreProcessorSyncPayload.TYPE,
                OreProcessorSyncPayload.STREAM_CODEC,
                ModNetwork::handleOreProcessorSyncClient
        );
        registrar.playToServer(
                OreProcessorActionPayload.TYPE,
                OreProcessorActionPayload.STREAM_CODEC,
                ModNetwork::handleOreProcessorActionServer
        );

        registrar.playToClient(AdvancedPanelPayload.TYPE, AdvancedPanelPayload.CODEC, (payload, context) ->
                context.enqueueWork(() -> {
                    if (context.player().containerMenu instanceof AdvancedMenu menu
                            && menu.containerId == payload.window() && menu.masterPos.equals(payload.master())) {
                        menu.applyPanel(payload.panel());
                    }
                }));

        // IE Extended multiblock payloads
        registrar.playToClient(
                IeExtSyncPayload.TYPE,
                IeExtSyncPayload.STREAM_CODEC,
                ModNetwork::handleIeExtSyncClient
        );
        registrar.playToServer(
                IeExtActionPayload.TYPE,
                IeExtActionPayload.STREAM_CODEC,
                ModNetwork::handleIeExtActionServer
        );
    }

    private static void handleIeExtSyncClient(IeExtSyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> clientIeExtSyncHandler.accept(payload));
    }

    private static void handleIeExtActionServer(IeExtActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            if (player.containerMenu instanceof IeExtActionHandler handler
                    && handler.getMachineKind() == payload.machineKind()
                    && handler.getMasterPos().equals(payload.masterPos())
                    && player.containerMenu.stillValid(player)) {
                handler.handleIeExtAction(player, payload.actionId(), payload.index(), payload.extra());
            }
        });
    }

    public static void sendIeExtSync(ServerPlayer player, IeExtSyncPayload payload) {
        PacketDistributor.sendToPlayer(player, payload);
    }

    public static void sendIeExtAction(IeExtActionPayload payload) {
        PacketDistributor.sendToServer(payload);
    }

    private static void handleOreProcessorRoutesClient(OreProcessorRoutesPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> OreProcessorRecipeCache.applyClientRoutes(payload.routes()));
    }

    private static void handleOreProcessorSyncClient(OreProcessorSyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> clientOreProcessorSyncHandler.accept(payload));
    }

    private static void handleOreProcessorActionServer(OreProcessorActionPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            if (player.containerMenu instanceof OreProcessorMenu menu
                    && menu.masterPos.equals(payload.masterPos()) && menu.stillValid(player)) {
                menu.handleAction(player, payload.action(), payload.index());
            }
        });
    }

    public static void sendOreProcessorRoutes(ServerPlayer player, List<CompiledOreRoute> routes) {
        PacketDistributor.sendToPlayer(player, new OreProcessorRoutesPayload(routes));
    }

    public static void sendOreProcessorRoutesToAll(MinecraftServer server, List<CompiledOreRoute> routes) {
        OreProcessorRoutesPayload payload = new OreProcessorRoutesPayload(routes);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            PacketDistributor.sendToPlayer(player, payload);
        }
    }

    public static void sendOreProcessorSync(ServerPlayer player, OreProcessorSyncPayload payload) {
        PacketDistributor.sendToPlayer(player, payload);
    }

    public static void sendOreProcessorAction(OreProcessorActionPayload payload) {
        PacketDistributor.sendToServer(payload);
    }

    private static void handleFullSyncClient(VeinFullSyncPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> clientFullSyncHandler.accept(payload.veins()));
    }

    private static void handleUpsertClient(VeinUpsertPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> clientUpsertHandler.accept(payload.veins()));
    }

    private static void handleRemoveClient(VeinRemovePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            payload.key().ifPresent(clientRemoveSingleHandler);
            payload.clearDimension().ifPresent(clientClearDimensionHandler);
        });
    }

    private static void handleSetDepletedServer(VeinSetDepletedPayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            if (payload.key() == null || !payload.key().isValidForNetwork()) {
                return;
            }
            VeinDiscoveryService.handleSetDepleted(player, payload.key(), payload.depleted());
        });
    }

    private static void handleDeleteServer(VeinDeletePayload payload, IPayloadContext context) {
        context.enqueueWork(() -> {
            if (!(context.player() instanceof ServerPlayer player)) {
                return;
            }
            if (payload.key() == null || !payload.key().isValidForNetwork()) {
                return;
            }
            VeinDiscoveryService.handleDelete(player, payload.key());
        });
    }

    public static void sendFullSync(ServerPlayer player, List<DiscoveredVein> veins) {
        PacketDistributor.sendToPlayer(player, new VeinFullSyncPayload(veins));
    }

    public static void sendUpsert(List<ServerPlayer> players, List<DiscoveredVein> veins) {
        if (players.isEmpty() || veins.isEmpty()) {
            return;
        }
        VeinUpsertPayload payload = new VeinUpsertPayload(veins);
        for (ServerPlayer player : players) {
            PacketDistributor.sendToPlayer(player, payload);
        }
    }

    public static void sendRemoveSingle(List<ServerPlayer> players, VeinKey key) {
        if (players.isEmpty() || key == null) {
            return;
        }
        VeinRemovePayload payload = VeinRemovePayload.single(key);
        for (ServerPlayer player : players) {
            PacketDistributor.sendToPlayer(player, payload);
        }
    }

    public static void sendClearDimension(List<ServerPlayer> players, ResourceLocation dimension) {
        if (players.isEmpty() || dimension == null) {
            return;
        }
        VeinRemovePayload payload = VeinRemovePayload.clearDimension(dimension);
        for (ServerPlayer player : players) {
            PacketDistributor.sendToPlayer(player, payload);
        }
    }

    public static void sendSetDepletedToServer(VeinKey key, boolean depleted) {
        PacketDistributor.sendToServer(new VeinSetDepletedPayload(key, depleted));
    }

    public static void sendDeleteToServer(VeinKey key) {
        PacketDistributor.sendToServer(new VeinDeletePayload(key));
    }
}
