package com.xnfu.crust_to_cosmos.client.advanced;

import com.google.gson.JsonObject;
import com.supermartijn642.fusion.api.texture.types.connecting.predicates.ConnectionDirection;
import com.supermartijn642.fusion.api.texture.types.connecting.predicates.ConnectionPredicate;
import com.supermartijn642.fusion.api.texture.types.connecting.predicates.DefaultConnectionPredicates;
import com.supermartijn642.fusion.api.texture.types.connecting.predicates.FusionConnectionPredicateRegistry;
import com.supermartijn642.fusion.api.texture.types.connecting.predicates.SensitiveConnectionPredicate;
import com.supermartijn642.fusion.api.util.Serializer;
import com.xnfu.crust_to_cosmos.feature.advanced.AdvancedSocket;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.AddPackFindersEvent;

/** Loaded only with Fusion on the physical client. No changes to server block states. */
final class FusionPanels implements SensitiveConnectionPredicate {
    private static final FusionPanels INSTANCE = new FusionPanels();
    private static final ConnectionPredicate VISIBLE = DefaultConnectionPredicates.isFaceVisible();
    private static final Serializer<FusionPanels> SERIALIZER = new Serializer<>() {
        @Override public FusionPanels deserialize(JsonObject json) { return INSTANCE; }
        @Override public JsonObject serialize(FusionPanels predicate) { return new JsonObject(); }
    };

    static void init(IEventBus bus) {
        FusionConnectionPredicateRegistry.registerConnectionPredicate(
                ResourceLocation.fromNamespaceAndPath("crust_to_cosmos", "machine_panel"), SERIALIZER);
        bus.addListener(FusionPanels::mount);
    }

    private static void mount(AddPackFindersEvent event) {
        event.addPackFinders(ResourceLocation.fromNamespaceAndPath("crust_to_cosmos", "resourcepacks/ctc_connected"),
                PackType.CLIENT_RESOURCES, Component.literal("Crust to Cosmos · Connected machinery"),
                PackSource.BUILT_IN, true, Pack.Position.TOP);
    }

    @Override
    public boolean shouldConnect(BlockGetter level, BlockPos pos, Direction face, BlockState own,
                                 BlockState other, BlockState inFront, ConnectionDirection direction) {
        // Same-material glass hides internal faces despite having no opaque occlusion shape.
        if (own == null) return false;
        own = AdvancedSocket.surfaceState(level, pos, own);
        return AdvancedSocket.continuesSurface(own, other)
                && !other.skipRendering(inFront, face)
                && VISIBLE.shouldConnect(level, pos, face, own, other, inFront, direction);
    }

    @Override public Serializer<FusionPanels> getSerializer() { return SERIALIZER; }
}
