package com.xnfu.crust_to_cosmos.client.advanced;

import com.xnfu.crust_to_cosmos.feature.advanced.AdvancedBlockEntity;
import com.xnfu.crust_to_cosmos.feature.advanced.AdvancedSocket;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;

import java.util.function.Function;

/** Let the same model inspect projected neighbours and old per-cell proxy saves. */
public record SurfaceView(BlockAndTintGetter level, Function<BlockPos, BlockState> states) implements BlockAndTintGetter {
    static SurfaceView saved(BlockAndTintGetter level) {
        return new SurfaceView(level, pos -> {
            var state = level.getBlockState(pos);
            if (AdvancedSocket.isSavedProxy(state) && level.getBlockEntity(pos) instanceof AdvancedBlockEntity be)
                return AdvancedSocket.proxyDisplay(be);
            return state;
        });
    }

    @Override public BlockState getBlockState(BlockPos pos) {
        var state = states.apply(pos);
        return state == null ? Blocks.AIR.defaultBlockState() : state;
    }

    @Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
    @Override public BlockEntity getBlockEntity(BlockPos pos) { return null; }
    @Override public int getHeight() { return level.getHeight(); }
    @Override public int getMinBuildHeight() { return level.getMinBuildHeight(); }
    @Override public LevelLightEngine getLightEngine() { return level.getLightEngine(); }
    @Override public float getShade(Direction side, boolean shade) { return level.getShade(side, shade); }
    @Override public int getBlockTint(BlockPos pos, ColorResolver colors) { return level.getBlockTint(pos, colors); }
}
