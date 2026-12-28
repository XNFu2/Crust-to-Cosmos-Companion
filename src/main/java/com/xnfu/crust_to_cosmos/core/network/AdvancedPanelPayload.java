package com.xnfu.crust_to_cosmos.core.network;

import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Window-scoped readout. Clicks use the vanilla container button packet. */
public record AdvancedPanelPayload(int window, BlockPos master, CompoundTag panel) implements CustomPacketPayload {
    public static final Type<AdvancedPanelPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath(CrustToCosmosCompanion.MODID, "advanced_panel"));
    public static final StreamCodec<RegistryFriendlyByteBuf, AdvancedPanelPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, AdvancedPanelPayload::window,
            BlockPos.STREAM_CODEC, AdvancedPanelPayload::master,
            ByteBufCodecs.COMPOUND_TAG, AdvancedPanelPayload::panel,
            AdvancedPanelPayload::new
    );

    @Override public Type<AdvancedPanelPayload> type() { return TYPE; }
}
