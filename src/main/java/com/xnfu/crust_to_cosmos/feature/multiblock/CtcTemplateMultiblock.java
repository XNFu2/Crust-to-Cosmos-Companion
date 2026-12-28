package com.xnfu.crust_to_cosmos.feature.multiblock;

import blusunrize.immersiveengineering.api.IEProperties;
import blusunrize.immersiveengineering.api.multiblocks.ClientMultiblocks;
import blusunrize.immersiveengineering.api.multiblocks.blocks.logic.IMultiblockBE;
import blusunrize.immersiveengineering.api.utils.DirectionUtils;
import blusunrize.immersiveengineering.api.multiblocks.blocks.MultiblockRegistration;
import blusunrize.immersiveengineering.common.blocks.multiblocks.IETemplateMultiblock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Mirror;

import java.util.function.Consumer;
import java.util.function.Function;

/**
 * Shared {@link IETemplateMultiblock} base for all five Crust to Cosmos IE multiblocks.
 * Wires client manual rendering data through a single {@code Dist.CLIENT} factory hook.
 */
public class CtcTemplateMultiblock extends IETemplateMultiblock {
    private static volatile Function<CtcMultiblockStructure, ClientMultiblocks.MultiblockManualData> clientManualDataFactory;

    private final CtcMultiblockStructure structure;
    private final float manualScale;

    public static void setClientManualDataFactory(
            Function<CtcMultiblockStructure, ClientMultiblocks.MultiblockManualData> factory
    ) {
        clientManualDataFactory = factory;
    }

    public CtcTemplateMultiblock(
            ResourceLocation templateId,
            CtcMultiblockStructure structure,
            float manualScale,
            MultiblockRegistration<?> registration
    ) {
        super(
                templateId,
                structure.masterPos(),
                structure.triggerPos(),
                new BlockPos(structure.sizeX(), structure.sizeY(), structure.sizeZ()),
                registration
        );
        this.structure = structure;
        this.manualScale = manualScale;
    }

    public CtcMultiblockStructure getStructureDef() {
        return structure;
    }

    @Override
    public boolean canBeMirrored() {
        return false;
    }

    /**
     * Match IE's restoration transform, but never fill a hole with a free block or
     * overwrite a neighbour when a damaged or older structure has a different footprint.
     */
    @Override
    public void disassemble(Level world, BlockPos origin, boolean mirrored, Direction clickDirectionAtCreation) {
        var rotation = DirectionUtils.getRotationBetweenFacings(Direction.NORTH, clickDirectionAtCreation);
        if (rotation == null) return;
        var mirror = mirrored ? Mirror.FRONT_BACK : Mirror.NONE;
        for (var info : getStructure(world)) {
            BlockPos pos = withSettingsAndOffset(origin, info.pos(), mirror, rotation);
            var state = world.getBlockState(pos);
            if (!state.is(getBlock()) || state.getValue(IEProperties.FACING_HORIZONTAL) != clickDirectionAtCreation
                    || !(world.getBlockEntity(pos) instanceof IMultiblockBE<?> part)
                    || !part.getHelper().getPositionInMB().equals(info.pos())) continue;
            prepareBlockForDisassembly(world, pos);
            world.setBlockAndUpdate(pos, applyToState(info.state(), mirror, rotation));
        }
    }

    @Override
    public float getManualScale() {
        return manualScale;
    }

    @Override
    public void initializeClient(Consumer<ClientMultiblocks.MultiblockManualData> consumer) {
        Function<CtcMultiblockStructure, ClientMultiblocks.MultiblockManualData> factory = clientManualDataFactory;
        if (factory != null) {
            ClientMultiblocks.MultiblockManualData data = factory.apply(structure);
            if (data != null) {
                consumer.accept(data);
            }
        }
    }
}
