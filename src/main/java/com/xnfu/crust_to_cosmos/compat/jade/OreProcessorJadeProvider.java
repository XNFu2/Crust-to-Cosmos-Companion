package com.xnfu.crust_to_cosmos.compat.jade;

import blusunrize.immersiveengineering.api.multiblocks.blocks.logic.IMultiblockBE;
import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import com.xnfu.crust_to_cosmos.feature.multiblock.CtcPartVisualRole;
import com.xnfu.crust_to_cosmos.feature.multiblock.LongEnergyBuffer;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.multiblock.OreProcessorState;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.multiblock.OreProcessorStructure;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.IServerDataProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.JadeIds;
import snownee.jade.api.TooltipPosition;
import snownee.jade.api.config.IPluginConfig;

/**
 * Provides concise Jade HUD details on any part of a formed Integrated Ore Processing Plant.
 */
public final class OreProcessorJadeProvider implements IBlockComponentProvider, IServerDataProvider<BlockAccessor> {
    public static final ResourceLocation UID =
            ResourceLocation.fromNamespaceAndPath(CrustToCosmosCompanion.MODID, "ore_processor_info");

    public static final OreProcessorJadeProvider INSTANCE = new OreProcessorJadeProvider();

    private OreProcessorJadeProvider() {
    }

    @Override
    public ResourceLocation getUid() {
        return UID;
    }

    @Override
    public void appendServerData(CompoundTag data, BlockAccessor accessor) {
        BlockEntity be = accessor.getBlockEntity();
        if (!(be instanceof IMultiblockBE<?> mbBe)) {
            return;
        }
        var helper = mbBe.getHelper();
        if (helper == null) {
            return;
        }
        Object st = helper.getState();
        var posInMb = helper.getPositionInMB();
        if (!(st instanceof OreProcessorState ops) || posInMb == null) {
            return;
        }
        data.putBoolean("isCtcOp", true);
        data.putInt("opStatus", ops.status.ordinal());
        data.putLong("opEnergy", ops.energy.getLongEnergyStored());
        data.putLong("opEnergyCap", ops.getEnergyCapacity());
        if (ops.activeJob != null) {
            data.putInt("opProg", ops.activeJob.progress);
            data.putInt("opTot", ops.activeJob.totalTicks);
            data.putInt("opPar", ops.activeJob.parallelCount);
            if (ops.activeJob.routeId != null) {
                data.putString("opRoute", ops.activeJob.routeId.getPath().replace("auto/", ""));
            }
        }
        var role = OreProcessorStructure.INSTANCE.getVisualRole(posInMb);
        if (role != CtcPartVisualRole.NONE) {
            data.putString("opPort", role.getLangSuffix());
        }
    }

    @Override
    public int getDefaultPriority() {
        // Jade's generic FE provider has already populated its 32-bit gauge.
        return TooltipPosition.BODY + 1100;
    }

    @Override
    public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
        CompoundTag data = accessor.getServerData();
        if (!data.getBoolean("isCtcOp")) {
            return;
        }
        tooltip.remove(JadeIds.UNIVERSAL_ENERGY_STORAGE);
        OreProcessorState.Status status = OreProcessorState.Status.byOrdinal(data.getInt("opStatus"));
        Component statusComp = Component.translatable("gui.crust_to_cosmos.ore_processor.status." + status.getKey());
        if (data.contains("opPar") && data.getInt("opPar") > 0) {
            tooltip.add(Component.translatable("jade.crust_to_cosmos.ore_processor.status_parallel",
                    statusComp, data.getInt("opPar")).withStyle(ChatFormatting.AQUA));
        } else {
            tooltip.add(statusComp.copy().withStyle(ChatFormatting.GRAY));
        }

        if (data.contains("opTot") && data.getInt("opTot") > 0) {
            int prog = data.getInt("opProg");
            int tot = data.getInt("opTot");
            int pct = Math.min(100, (int) Math.round(prog * 100.0 / tot));
            String secLeft = String.format("%.1f", Math.max(0, tot - prog) / 20.0);
            tooltip.add(Component.translatable("jade.crust_to_cosmos.ore_processor.progress", pct, secLeft)
                    .withStyle(ChatFormatting.GREEN));
        }

        if (data.contains("opRoute")) {
            tooltip.add(Component.translatable("jade.crust_to_cosmos.ore_processor.route", data.getString("opRoute"))
                    .withStyle(ChatFormatting.YELLOW));
        }

        long e = data.getLong("opEnergy");
        long cap = Math.max(1L, data.getLong("opEnergyCap"));
        tooltip.add(Component.translatable("gui.crust_to_cosmos.ore_processor.energy",
                LongEnergyBuffer.formatFe(e), LongEnergyBuffer.formatFe(cap))
                .withStyle(ChatFormatting.GOLD));

        if (data.contains("opPort")) {
            tooltip.add(Component.translatable("jade.crust_to_cosmos.ore_processor.port." + data.getString("opPort"))
                    .withStyle(ChatFormatting.DARK_AQUA));
        }
    }
}
