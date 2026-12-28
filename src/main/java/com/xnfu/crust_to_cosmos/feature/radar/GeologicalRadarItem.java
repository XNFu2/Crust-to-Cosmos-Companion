package com.xnfu.crust_to_cosmos.feature.radar;

import com.xnfu.crust_to_cosmos.core.registry.ModRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.energy.IEnergyStorage;

import java.util.List;

/**
 * BlockItem for {@link GeologicalRadarBlock} preserving stored FE in a 1.21.1 data component.
 */
public class GeologicalRadarItem extends BlockItem {
    public GeologicalRadarItem(Block block) {
        super(block, new Item.Properties().stacksTo(1));
    }

    public static int getEnergyStored(ItemStack stack) {
        return Math.max(0, Math.min(GeologicalRadarBlockEntity.ENERGY_CAPACITY,
                stack.getOrDefault(ModRegistry.RADAR_ENERGY.get(), 0)));
    }

    public static void setEnergyStored(ItemStack stack, int energy) {
        int clamped = Math.max(0, Math.min(GeologicalRadarBlockEntity.ENERGY_CAPACITY, energy));
        if (clamped == 0) {
            stack.remove(ModRegistry.RADAR_ENERGY.get());
        } else {
            stack.set(ModRegistry.RADAR_ENERGY.get(), clamped);
        }
    }

    @Override
    public void appendHoverText(
            ItemStack stack,
            TooltipContext context,
            List<Component> tooltipComponents,
            TooltipFlag tooltipFlag
    ) {
        super.appendHoverText(stack, context, tooltipComponents, tooltipFlag);
        tooltipComponents.add(Component.translatable("tooltip.crust_to_cosmos.geological_radar.desc")
                .withStyle(ChatFormatting.GRAY));
        tooltipComponents.add(Component.translatable("tooltip.crust_to_cosmos.geological_radar.range")
                .withStyle(ChatFormatting.DARK_AQUA));
        int energy = getEnergyStored(stack);
        tooltipComponents.add(Component.translatable(
                "tooltip.crust_to_cosmos.geological_radar.energy",
                energy,
                GeologicalRadarBlockEntity.ENERGY_CAPACITY
        ).withStyle(energy > 0 ? ChatFormatting.RED : ChatFormatting.DARK_GRAY));
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return getEnergyStored(stack) > 0;
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        return Math.round(13.0F * getEnergyStored(stack) / (float) GeologicalRadarBlockEntity.ENERGY_CAPACITY);
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return 0xFF42A5F5;
    }

    public static final class ItemEnergyStorage implements IEnergyStorage {
        private final ItemStack stack;

        public ItemEnergyStorage(ItemStack stack) {
            this.stack = stack;
        }

        @Override
        public int receiveEnergy(int toReceive, boolean simulate) {
            if (toReceive <= 0) {
                return 0;
            }
            int current = GeologicalRadarItem.getEnergyStored(stack);
            int accepted = Math.min(GeologicalRadarBlockEntity.ENERGY_CAPACITY - current,
                    Math.min(GeologicalRadarBlockEntity.ENERGY_MAX_INPUT, toReceive));
            if (!simulate && accepted > 0) {
                setEnergyStored(stack, current + accepted);
            }
            return accepted;
        }

        @Override
        public int extractEnergy(int toExtract, boolean simulate) {
            return 0;
        }

        @Override
        public int getEnergyStored() {
            return GeologicalRadarItem.getEnergyStored(stack);
        }

        @Override
        public int getMaxEnergyStored() {
            return GeologicalRadarBlockEntity.ENERGY_CAPACITY;
        }

        @Override
        public boolean canExtract() {
            return false;
        }

        @Override
        public boolean canReceive() {
            return true;
        }
    }
}
