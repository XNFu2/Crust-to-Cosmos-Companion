package com.xnfu.crust_to_cosmos.feature.advanced;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;

import java.util.Locale;

/** A construction block keeps its registry identity. Only attached states own a proxy. */
final class AdvancedComponentBlock extends AdvancedPartBlock {
    enum Assembly implements StringRepresentable {
        NONE, SEPARATOR, TOWER;

        static Assembly of(AdvancedMachine machine) {
            return machine == AdvancedMachine.SEPARATOR ? SEPARATOR : TOWER;
        }

        @Override public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
    }

    // All variants are ordinary, full-size baked block models.
    enum Detail implements StringRepresentable {
        PLAIN, SWITCH, GAUGE, FEED, EJECT, FLUID, POWER, CORE, BAY;

        @Override public String getSerializedName() { return name().toLowerCase(Locale.ROOT); }
    }

    static final EnumProperty<Assembly> ASSEMBLY = EnumProperty.create("assembly", Assembly.class);
    static final EnumProperty<Detail> DETAIL = EnumProperty.create("detail", Detail.class);
    final String id;

    AdvancedComponentBlock(String id, Properties properties) {
        super(properties);
        this.id = id;
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.SOUTH)
                .setValue(ASSEMBLY, Assembly.NONE).setValue(DETAIL, Detail.PLAIN));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, ASSEMBLY, DETAIL);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return switch (state.getValue(ASSEMBLY)) {
            case NONE -> null;
            case SEPARATOR -> AdvancedMachine.SEPARATOR.proxyType().create(pos, state);
            case TOWER -> AdvancedMachine.TOWER.proxyType().create(pos, state);
        };
    }

    @Override
    public boolean skipRendering(BlockState state, BlockState adjacent, Direction face) {
        return id.equals("containment_glass") && adjacent.is(this) || super.skipRendering(state, adjacent, face);
    }
}
