package com.xnfu.crust_to_cosmos.core.network;

import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/**
 * Shared C2S action payload for IE Extended multiblock GUIs.
 */
public record IeExtActionPayload(
        int machineKind,
        BlockPos masterPos,
        int actionId,
        int index,
        String extra
) implements CustomPacketPayload {
    public static final int KIND_CAPACITOR = 1;
    public static final int KIND_PRESS = 2;
    public static final int KIND_PROCESSOR = 3;
    public static final int KIND_ASSEMBLER = 4;

    public static final Type<IeExtActionPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath(CrustToCosmosCompanion.MODID, "ie_ext_action"));

    public static final StreamCodec<RegistryFriendlyByteBuf, IeExtActionPayload> STREAM_CODEC =
            new StreamCodec<>() {
                @Override
                public IeExtActionPayload decode(RegistryFriendlyByteBuf buf) {
                    int kind = buf.readVarInt();
                    BlockPos pos = buf.readBlockPos();
                    int action = buf.readVarInt();
                    int idx = buf.readVarInt();
                    String extra = buf.readUtf(256);
                    return new IeExtActionPayload(kind, pos, action, idx, extra);
                }

                @Override
                public void encode(RegistryFriendlyByteBuf buf, IeExtActionPayload p) {
                    buf.writeVarInt(p.machineKind);
                    buf.writeBlockPos(p.masterPos);
                    buf.writeVarInt(p.actionId);
                    buf.writeVarInt(p.index);
                    buf.writeUtf(p.extra == null ? "" : p.extra, 256);
                }
            };

    public IeExtActionPayload(int machineKind, BlockPos masterPos, int actionId, int index) {
        this(machineKind, masterPos, actionId, index, "");
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
