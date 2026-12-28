package com.xnfu.crust_to_cosmos.core.network;

import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Shared S2C compact state sync payload for open IE Extended multiblock GUIs.
 */
public record IeExtSyncPayload(
        int machineKind,
        BlockPos masterPos,
        CompoundTag data
) implements CustomPacketPayload {
    public static final Type<IeExtSyncPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CrustToCosmosCompanion.MODID, "ie_ext_sync"));

    public static final StreamCodec<RegistryFriendlyByteBuf, IeExtSyncPayload> STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public IeExtSyncPayload decode(RegistryFriendlyByteBuf buf) {
                    int kind = buf.readVarInt();
                    BlockPos pos = buf.readBlockPos();
                    CompoundTag tag = buf.readNbt();
                    return new IeExtSyncPayload(kind, pos, tag == null ? new CompoundTag() : tag);
                }

                @Override
                public void encode(RegistryFriendlyByteBuf buf, IeExtSyncPayload p) {
                    buf.writeVarInt(p.machineKind);
                    buf.writeBlockPos(p.masterPos);
                    buf.writeNbt(p.data == null ? new CompoundTag() : p.data);
                }
            };

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
