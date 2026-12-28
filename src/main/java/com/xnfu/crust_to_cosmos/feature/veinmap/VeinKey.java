package com.xnfu.crust_to_cosmos.feature.veinmap;

import io.netty.buffer.ByteBuf;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

import java.util.Locale;

public record VeinKey(
        ResourceLocation dimension,
        int centerChunkX,
        int centerChunkZ,
        VeinCategory category,
        String mineralId
) {
    public static final int MAX_MINERAL_ID_LENGTH = 160;

    public static final StreamCodec<ByteBuf, VeinKey> STREAM_CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC, VeinKey::dimension,
            ByteBufCodecs.VAR_INT, VeinKey::centerChunkX,
            ByteBufCodecs.VAR_INT, VeinKey::centerChunkZ,
            VeinCategory.STREAM_CODEC, VeinKey::category,
            ByteBufCodecs.stringUtf8(MAX_MINERAL_ID_LENGTH), VeinKey::mineralId,
            VeinKey::new
    );

    public VeinKey(ResourceLocation dimension, int centerChunkX, int centerChunkZ, String mineralId) {
        this(dimension, centerChunkX, centerChunkZ, VeinCategory.IG_ORE, mineralId);
    }

    public VeinKey {
        if (dimension == null) {
            throw new IllegalArgumentException("dimension must not be null");
        }
        category = category == null ? VeinCategory.IG_ORE : category;
        mineralId = normalizeMineralId(mineralId);
    }

    public static String normalizeMineralId(String raw) {
        if (raw == null) {
            return "unknown";
        }
        String trimmed = raw.trim().toLowerCase(Locale.ROOT);
        if (trimmed.isEmpty()) {
            return "unknown";
        }
        if (trimmed.length() > MAX_MINERAL_ID_LENGTH) {
            return trimmed.substring(0, MAX_MINERAL_ID_LENGTH);
        }
        return trimmed;
    }

    public boolean isValidForNetwork() {
        return dimension != null
                && category != null
                && mineralId != null
                && !mineralId.isEmpty()
                && mineralId.length() <= MAX_MINERAL_ID_LENGTH
                && Math.abs(centerChunkX) <= 2_000_000
                && Math.abs(centerChunkZ) <= 2_000_000;
    }

    public CompoundTag toTag() {
        CompoundTag tag = new CompoundTag();
        tag.putString("dimension", dimension.toString());
        tag.putInt("chunkX", centerChunkX);
        tag.putInt("chunkZ", centerChunkZ);
        tag.putString("category", category.name());
        tag.putString("mineral", mineralId);
        return tag;
    }

    public static VeinKey fromTag(CompoundTag tag) {
        ResourceLocation dim = ResourceLocation.tryParse(tag.getString("dimension"));
        if (dim == null) {
            return null;
        }
        String mineral = tag.getString("mineral");
        if (mineral.isEmpty()) {
            return null;
        }
        VeinCategory category = tag.contains("category")
                ? VeinCategory.byName(tag.getString("category"))
                : VeinCategory.IG_ORE;
        return new VeinKey(dim, tag.getInt("chunkX"), tag.getInt("chunkZ"), category, mineral);
    }
}
