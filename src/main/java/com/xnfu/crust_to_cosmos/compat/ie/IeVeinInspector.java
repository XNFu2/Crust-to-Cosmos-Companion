package com.xnfu.crust_to_cosmos.compat.ie;

import blusunrize.immersiveengineering.api.crafting.StackWithChance;
import blusunrize.immersiveengineering.api.excavator.ExcavatorHandler;
import blusunrize.immersiveengineering.api.excavator.MineralMix;
import blusunrize.immersiveengineering.api.excavator.MineralVein;
import blusunrize.immersiveengineering.api.excavator.MineralWorldInfo;
import blusunrize.immersiveengineering.common.blocks.metal.SampleDrillBlockEntity;
import blusunrize.immersiveengineering.common.items.CoresampleItem;
import blusunrize.immersiveengineering.common.register.IEDataComponents;
import com.mojang.datafixers.util.Pair;
import com.xnfu.crust_to_cosmos.compat.ig.IgCompat;
import com.xnfu.crust_to_cosmos.feature.veinmap.InspectedDeposit;
import com.xnfu.crust_to_cosmos.feature.veinmap.VeinCategory;
import com.xnfu.crust_to_cosmos.feature.veinmap.VeinGrade;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ColumnPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.loading.FMLEnvironment;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Direct Immersive Engineering virtual mineral vein inspector.
 * Only loaded when {@code immersiveengineering} is present.
 */
final class IeVeinInspector {
    private static final Map<String, ItemStack> ICON_CACHE = new ConcurrentHashMap<>();
    private static final Map<String, Integer> COLOR_CACHE = new ConcurrentHashMap<>();

    private IeVeinInspector() {
    }

    static List<InspectedDeposit> scanVirtualVeins(ServerLevel level, ChunkPos centerChunk, int chunkRadius) {
        int r = Math.max(0, Math.min(32, chunkRadius));
        int minBlockX = (centerChunk.x - r) << 4;
        int maxBlockX = ((centerChunk.x + r) << 4) + 15;
        int minBlockZ = (centerChunk.z - r) << 4;
        int maxBlockZ = ((centerChunk.z + r) << 4) + 15;

        ResourceKey<Level> dimKey = level.dimension();
        List<MineralVein> snapshot = new ArrayList<>();
        var veinMap = ExcavatorHandler.getMineralVeinList();
        synchronized (veinMap) {
            Collection<MineralVein> dimVeins = veinMap.get(dimKey);
            if (dimVeins == null || dimVeins.isEmpty()) {
                return List.of();
            }
            for (MineralVein vein : dimVeins) {
                if (vein == null || vein.getPos() == null) {
                    continue;
                }
                ColumnPos pos = vein.getPos();
                if (pos.x() >= minBlockX && pos.x() <= maxBlockX
                        && pos.z() >= minBlockZ && pos.z() <= maxBlockZ) {
                    snapshot.add(vein);
                }
            }
        }

        if (snapshot.isEmpty()) {
            return List.of();
        }
        List<InspectedDeposit> results = new ArrayList<>(snapshot.size());
        for (MineralVein vein : snapshot) {
            InspectedDeposit deposit = toInspectedDeposit(level, vein);
            if (deposit != null) {
                results.add(deposit);
            }
        }
        return results;
    }

    static boolean isCoreSampleItem(ItemStack stack) {
        return stack.getItem() instanceof CoresampleItem;
    }

    static List<InspectedDeposit> extractCoreSampleVeins(ServerLevel level, ItemStack stack) {
        if (!(stack.getItem() instanceof CoresampleItem)) {
            return List.of();
        }
        CoresampleItem.ItemData data = stack.get(IEDataComponents.CORESAMPLE.get());
        if (data == null || data.veins().isEmpty() || data.position() == null
                || data.position().equals(CoresampleItem.SamplePosition.NONE)) {
            return List.of();
        }
        if (data.position().dimension() == null || !data.position().dimension().equals(level.dimension())) {
            return List.of();
        }

        ColumnPos samplePos = data.position().position();
        List<InspectedDeposit> results = new ArrayList<>();
        MineralWorldInfo worldInfo = ExcavatorHandler.getMineralWorldInfo(level, samplePos);
        if (worldInfo != null && !worldInfo.getAllVeins().isEmpty()) {
            for (Pair<MineralVein, Integer> pair : worldInfo.getAllVeins()) {
                InspectedDeposit deposit = toInspectedDeposit(level, pair.getFirst());
                if (deposit != null) {
                    results.add(deposit);
                }
            }
        }
        if (!results.isEmpty()) {
            return results;
        }

        // Fallback to raw VeinSample records stored on the core sample item
        long capacity = Math.max(1L, ExcavatorHandler.mineralVeinYield);
        int cx = samplePos.x() >> 4;
        int cz = samplePos.z() >> 4;
        BlockPos centerPos = new BlockPos(samplePos.x(), level.getSeaLevel(), samplePos.z());
        for (CoresampleItem.VeinSample vs : data.veins()) {
            if (vs == null || vs.mineral() == null) {
                continue;
            }
            long amount = Math.max(0L, capacity - vs.depletion());
            boolean depleted = amount <= 0L;
            VeinGrade grade = gradeFromRatio(amount, capacity, depleted);
            results.add(new InspectedDeposit(
                    VeinCategory.IE_MINERAL,
                    vs.mineral().toString(),
                    cx,
                    cz,
                    centerPos,
                    2,
                    "",
                    List.of(),
                    grade,
                    0,
                    amount,
                    capacity,
                    depleted
            ));
        }
        return results;
    }

    static List<InspectedDeposit> extractSampleDrillVeins(ServerLevel level, BlockPos pos) {
        BlockEntity be = level.getBlockEntity(pos);
        if (!(be instanceof SampleDrillBlockEntity drill)) {
            return List.of();
        }
        SampleDrillBlockEntity master = drill.master();
        if (master == null || !master.isSamplingFinished() || master.sample == null || master.sample.isEmpty()) {
            return List.of();
        }
        return extractCoreSampleVeins(level, master.sample);
    }

    private static InspectedDeposit toInspectedDeposit(ServerLevel level, MineralVein vein) {
        if (vein == null || vein.getPos() == null || vein.getMineralName() == null) {
            return null;
        }
        ColumnPos col = vein.getPos();
        int chunkX = col.x() >> 4;
        int chunkZ = col.z() >> 4;
        BlockPos centerPos = new BlockPos(col.x(), level.getSeaLevel(), col.z());

        long capacity = Math.max(1L, ExcavatorHandler.mineralVeinYield);
        boolean depleted = vein.isDepleted();
        long amount = depleted ? 0L : Math.max(0L, capacity - vein.getDepletion());
        VeinGrade grade = gradeFromRatio(amount, capacity, depleted);
        int footprintRadius = Math.max(1, Math.min(3, (vein.getRadius() + 8) / 16));

        String primaryProduct = "";
        List<String> associates = new ArrayList<>();
        MineralMix mix = vein.getMineral(level);
        if (mix != null && mix.outputs != null) {
            Set<String> seen = new LinkedHashSet<>();
            for (StackWithChance output : mix.outputs) {
                if (output == null || output.stack() == null) {
                    continue;
                }
                ItemStack outStack = output.stack().get();
                if (outStack == null || outStack.isEmpty()) {
                    continue;
                }
                ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(outStack.getItem());
                String idStr = itemId.toString();
                if (seen.add(idStr)) {
                    if (primaryProduct.isEmpty()) {
                        primaryProduct = idStr;
                    } else if (associates.size() < 6) {
                        associates.add(idStr);
                    }
                }
            }
        }

        return new InspectedDeposit(
                VeinCategory.IE_MINERAL,
                vein.getMineralName().toString(),
                chunkX,
                chunkZ,
                centerPos,
                footprintRadius,
                primaryProduct,
                associates,
                grade,
                0,
                amount,
                capacity,
                depleted
        );
    }

    private static VeinGrade gradeFromRatio(long amount, long capacity, boolean depleted) {
        if (depleted || amount <= 0L) {
            return VeinGrade.DEPLETED;
        }
        double ratio = capacity > 0L ? (double) amount / (double) capacity : 0.0D;
        if (ratio >= 0.70D) {
            return VeinGrade.RICH;
        }
        if (ratio >= 0.35D) {
            return VeinGrade.NORMAL;
        }
        return VeinGrade.POOR;
    }

    static Component getDisplayName(String mineralId) {
        if (mineralId == null || mineralId.isBlank()) {
            return Component.literal("Unknown Mineral");
        }
        ResourceLocation rl = ResourceLocation.tryParse(mineralId);
        if (rl != null) {
            String key = MineralMix.getTranslationKey(rl);
            if (Language.getInstance().has(key)) {
                return Component.translatable(key);
            }
            return Component.literal(IgCompat.formatFallbackName(rl.getPath()));
        }
        return Component.literal(IgCompat.formatFallbackName(mineralId));
    }

    static ItemStack getCachedIcon(String mineralId, String primaryProduct) {
        String cacheKey = (mineralId == null ? "" : mineralId) + "|" + (primaryProduct == null ? "" : primaryProduct);
        return ICON_CACHE.computeIfAbsent(cacheKey, k -> resolveIcon(mineralId, primaryProduct));
    }

    private static ItemStack resolveIcon(String mineralId, String primaryProduct) {
        if (FMLEnvironment.dist == Dist.CLIENT && mineralId != null && !mineralId.isBlank()) {
            ItemStack fromMix = ClientOnly.lookupMixIcon(mineralId);
            if (!fromMix.isEmpty()) {
                return fromMix;
            }
        }
        if (primaryProduct != null && !primaryProduct.isBlank()) {
            ResourceLocation itemRl = ResourceLocation.tryParse(primaryProduct);
            if (itemRl != null && BuiltInRegistries.ITEM.containsKey(itemRl)) {
                Item item = BuiltInRegistries.ITEM.get(itemRl);
                if (item != Items.AIR) {
                    return new ItemStack(item);
                }
            }
        }
        return new ItemStack(Items.IRON_PICKAXE);
    }

    static int getCachedThemeColor(String mineralId) {
        if (mineralId == null || mineralId.isBlank()) {
            return 0xD49B38;
        }
        return COLOR_CACHE.computeIfAbsent(mineralId.toLowerCase(Locale.ROOT), IeVeinInspector::resolveThemeColor);
    }

    private static int resolveThemeColor(String lowerId) {
        if (lowerId.contains("iron") || lowerId.contains("magnetite") || lowerId.contains("hematite") || lowerId.contains("limonite")) {
            return 0xC97A63;
        }
        if (lowerId.contains("copper") || lowerId.contains("chalco") || lowerId.contains("cuprite")) {
            return 0xE07A3D;
        }
        if (lowerId.contains("gold") || lowerId.contains("auric")) {
            return 0xFFD24D;
        }
        if (lowerId.contains("bauxite") || lowerId.contains("alumin")) {
            return 0xC8A986;
        }
        if (lowerId.contains("galena") || lowerId.contains("lead")) {
            return 0x7A8CA8;
        }
        if (lowerId.contains("silver")) {
            return 0xCFD8E3;
        }
        if (lowerId.contains("nickel") || lowerId.contains("millerite")) {
            return 0xB8C78B;
        }
        if (lowerId.contains("uran") || lowerId.contains("pitchblende")) {
            return 0x62E054;
        }
        if (lowerId.contains("coal") || lowerId.contains("lignite") || lowerId.contains("graphite")) {
            return 0x737982;
        }
        if (lowerId.contains("cassiterite") || lowerId.contains("tin")) {
            return 0xAEB8C4;
        }
        if (lowerId.contains("platinum") || lowerId.contains("platin")) {
            return 0x9DE5F2;
        }
        if (lowerId.contains("tungsten") || lowerId.contains("wolfram") || lowerId.contains("scheelite")) {
            return 0x8A94B8;
        }
        if (lowerId.contains("zinc") || lowerId.contains("sphalerite")) {
            return 0xA6C0AD;
        }
        if (lowerId.contains("quartz") || lowerId.contains("amethyst") || lowerId.contains("beryl")) {
            return 0xE6C6FF;
        }
        if (lowerId.contains("lapis") || lowerId.contains("lazuli")) {
            return 0x4A78FF;
        }
        if (lowerId.contains("redstone") || lowerId.contains("cinnabar")) {
            return 0xE64949;
        }
        if (lowerId.contains("sulfur") || lowerId.contains("pyrite")) {
            return 0xE8D64D;
        }
        if (lowerId.contains("salt") || lowerId.contains("halite") || lowerId.contains("gypsum")) {
            return 0xE8DFD5;
        }
        // Deterministic warm metallic fallback
        int hash = lowerId.hashCode();
        int r = 140 + Math.abs((hash >> 16) & 0x6F);
        int g = 115 + Math.abs((hash >> 8) & 0x6F);
        int b = 80 + Math.abs(hash & 0x5F);
        return (Math.min(255, r) << 16) | (Math.min(255, g) << 8) | Math.min(255, b);
    }

    private static final class ClientOnly {
        private static ItemStack lookupMixIcon(String mineralId) {
            try {
                ResourceLocation rl = ResourceLocation.tryParse(mineralId);
                if (rl == null) {
                    return ItemStack.EMPTY;
                }
                Minecraft mc = Minecraft.getInstance();
                if (mc.level == null) {
                    return ItemStack.EMPTY;
                }
                RecipeHolder<?> holder = mc.level.getRecipeManager().byKey(rl).orElse(null);
                if (holder != null && holder.value() instanceof MineralMix mix && mix.outputs != null) {
                    for (StackWithChance output : mix.outputs) {
                        if (output != null && output.stack() != null) {
                            ItemStack stack = output.stack().get();
                            if (stack != null && !stack.isEmpty()) {
                                return stack.copy();
                            }
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
            return ItemStack.EMPTY;
        }
    }
}
