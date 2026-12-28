package com.xnfu.crust_to_cosmos.compat.jade;

import blusunrize.immersiveengineering.api.IEEnums.IOSideConfig;
import blusunrize.immersiveengineering.api.multiblocks.blocks.logic.IMultiblockBE;
import com.xnfu.crust_to_cosmos.CrustToCosmosCompanion;
import com.xnfu.crust_to_cosmos.feature.ieext.assembler.PrecisionAssemblerState;
import com.xnfu.crust_to_cosmos.feature.ieext.assembler.PrecisionAssemblerStructure;
import com.xnfu.crust_to_cosmos.feature.ieext.capacitor.HvCapacitorState;
import com.xnfu.crust_to_cosmos.feature.ieext.capacitor.HvCapacitorStructure;
import com.xnfu.crust_to_cosmos.feature.multiblock.CtcPartVisualRole;
import com.xnfu.crust_to_cosmos.feature.multiblock.LongEnergyBuffer;
import com.xnfu.crust_to_cosmos.feature.ieext.press.HeavyPressState;
import com.xnfu.crust_to_cosmos.feature.ieext.press.HeavyPressStructure;
import com.xnfu.crust_to_cosmos.feature.ieext.processor.UniversalProcessorState;
import com.xnfu.crust_to_cosmos.feature.ieext.processor.UniversalProcessorStructure;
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
 * Concise Jade HUD provider for all four IE Extended multiblocks.
 */
public final class IeExtJadeProvider implements IBlockComponentProvider, IServerDataProvider<BlockAccessor> {
    public static final ResourceLocation UID =
            ResourceLocation.fromNamespaceAndPath(CrustToCosmosCompanion.MODID, "ie_ext_info");

    public static final IeExtJadeProvider INSTANCE = new IeExtJadeProvider();

    private IeExtJadeProvider() {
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
        if (st == null || posInMb == null) {
            return;
        }

        if (st instanceof HvCapacitorState cs) {
            data.putString("ctcIeKind", "cap");
            data.putLong("e", cs.energy.getLongEnergyStored());
            data.putLong("cap", cs.energy.getLongMaxEnergyStored());
            data.putLong("net", cs.energy.getAvgNetFePerTick());
            var pd = HvCapacitorStructure.findPort(posInMb);
            if (pd != null) {
                data.putString("portMode", cs.portConfigs[pd.index()].getSerializedName());
                data.putString("portKey", pd.key());
            }
        } else if (st instanceof HeavyPressState ps) {
            data.putString("ctcIeKind", "press");
            data.putString("statusKey", "gui.crust_to_cosmos.press.status." + ps.status.getKey());
            data.putLong("e", ps.energy.getLongEnergyStored());
            data.putLong("cap", ps.energy.getLongMaxEnergyStored());
            if (ps.activeJob != null) {
                data.putInt("prog", ps.activeJob.progress);
                data.putInt("tot", ps.activeJob.totalTicks);
                data.putInt("par", ps.activeJob.parallel);
            }
            int feed = HeavyPressStructure.DEDICATED_INPUTS.indexOf(posInMb);
            if (feed >= 0) data.putInt("pressStation", feed + 1);
            if (HeavyPressStructure.ITEM_IN.equals(posInMb)) data.putBoolean("pressShared", true);
            var role = HeavyPressStructure.INSTANCE.getVisualRole(posInMb);
            if (role != CtcPartVisualRole.NONE) data.putString("role", role.getLangSuffix());
        } else if (st instanceof UniversalProcessorState us) {
            data.putString("ctcIeKind", "proc");
            data.putString("mode", us.mode.getKey());
            data.putString("statusKey", "gui.crust_to_cosmos.processor.status." + us.status.getKey());
            data.putLong("e", us.energy.getLongEnergyStored());
            data.putLong("cap", us.energy.getLongMaxEnergyStored());
            if (us.activeJob != null) {
                data.putInt("prog", us.activeJob.progress);
                data.putInt("tot", us.activeJob.totalTicks);
                data.putInt("par", us.activeJob.parallel);
            }
            var role = UniversalProcessorStructure.INSTANCE.getVisualRole(posInMb);
            if (role != CtcPartVisualRole.NONE) data.putString("role", role.getLangSuffix());
        } else if (st instanceof PrecisionAssemblerState as) {
            data.putString("ctcIeKind", "asm");
            data.putString("statusKey", "gui.crust_to_cosmos.assembler.status." + as.status.getKey());
            data.putLong("e", as.energy.getLongEnergyStored());
            data.putLong("cap", as.energy.getLongMaxEnergyStored());
            if (as.activeJob != null) {
                data.putInt("prog", as.activeJob.progress);
                data.putInt("tot", as.activeJob.totalTicks);
                data.putInt("par", as.activeJob.parallel);
            }
            var role = PrecisionAssemblerStructure.INSTANCE.getVisualRole(posInMb);
            if (role != CtcPartVisualRole.NONE) data.putString("role", role.getLangSuffix());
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
        if (!data.contains("ctcIeKind")) {
            return;
        }
        tooltip.remove(JadeIds.UNIVERSAL_ENERGY_STORAGE);
        String kind = data.getString("ctcIeKind");
        long e = data.getLong("e");
        long cap = Math.max(1L, data.getLong("cap"));

        if ("cap".equals(kind)) {
            double pct = 100.0 * ((double) e / (double) cap);
            tooltip.add(Component.literal(LongEnergyBuffer.formatFe(e) + " / " + LongEnergyBuffer.formatFe(cap)
                    + String.format(" FE (%.1f%%)", pct)).withStyle(ChatFormatting.GOLD));
            long net = data.getLong("net");
            String flow = (net >= 0 ? "+" : "") + LongEnergyBuffer.formatFe(net) + " FE/t";
            tooltip.add(Component.translatable("jade.crust_to_cosmos.cap.flow", flow)
                    .withStyle(net > 0 ? ChatFormatting.GREEN : (net < 0 ? ChatFormatting.RED : ChatFormatting.GRAY)));
            if (data.contains("portMode")) {
                String m = data.getString("portMode");
                ChatFormatting col = m.equals(IOSideConfig.INPUT.getSerializedName()) ? ChatFormatting.AQUA
                        : (m.equals(IOSideConfig.OUTPUT.getSerializedName()) ? ChatFormatting.GOLD : ChatFormatting.GRAY);
                tooltip.add(Component.translatable("msg.crust_to_cosmos.cap_port_changed",
                        Component.translatable("gui.crust_to_cosmos.cap.port." + data.getString("portKey")),
                        Component.translatable("gui.crust_to_cosmos.cap.mode." + m)).withStyle(col));
            }
            return;
        }

        if ("proc".equals(kind) && data.contains("mode")) {
            tooltip.add(Component.translatable("gui.crust_to_cosmos.processor.mode." + data.getString("mode"))
                    .withStyle(ChatFormatting.YELLOW));
        }

        if (data.contains("statusKey")) {
            Component statusComp = Component.translatable(data.getString("statusKey"));
            if (data.contains("par") && data.getInt("par") > 0) {
                tooltip.add(Component.translatable("jade.crust_to_cosmos.ore_processor.status_parallel",
                        statusComp, data.getInt("par")).withStyle(ChatFormatting.AQUA));
            } else {
                tooltip.add(statusComp.copy().withStyle(ChatFormatting.GRAY));
            }
        }

        if (data.contains("tot") && data.getInt("tot") > 0) {
            int prog = data.getInt("prog");
            int tot = data.getInt("tot");
            int pct = Math.min(100, (int) Math.round(prog * 100.0 / tot));
            tooltip.add(Component.translatable("jade.crust_to_cosmos.ore_processor.progress",
                    pct, String.format("%.1f", Math.max(0, tot - prog) / 20.0)).withStyle(ChatFormatting.GREEN));
        }

        tooltip.add(Component.literal(LongEnergyBuffer.formatFe(e) + " / " + LongEnergyBuffer.formatFe(cap) + " FE")
                .withStyle(ChatFormatting.GOLD));

        if (data.contains("pressStation")) {
            int station = data.getInt("pressStation");
            tooltip.add(Component.translatable("gui.crust_to_cosmos.press.feed", station < 10 ? "0" + station : "10")
                    .withStyle(ChatFormatting.AQUA));
        } else if (data.getBoolean("pressShared")) {
            tooltip.add(Component.translatable("gui.crust_to_cosmos.press.shared").withStyle(ChatFormatting.AQUA));
        } else if (data.contains("role")) {
            tooltip.add(Component.translatable("jade.crust_to_cosmos.ieext.port." + data.getString("role"))
                    .withStyle(ChatFormatting.DARK_AQUA));
        }
    }
}
