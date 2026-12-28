package com.xnfu.crust_to_cosmos.client.ieext;

import com.xnfu.crust_to_cosmos.client.multiblock.MachineRenderer;
import com.xnfu.crust_to_cosmos.feature.ieext.processor.UniversalProcessorState;
import com.xnfu.crust_to_cosmos.feature.ieext.processor.UniversalProcessorStructure;
import com.mojang.math.Axis;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;

public final class UniversalProcessorRenderer extends MachineRenderer<UniversalProcessorState> {
    public UniversalProcessorRenderer() {
        super(UniversalProcessorStructure.INSTANCE);
    }

    @Override
    protected void renderMachine(UniversalProcessorState state, Scene scene) {
        scene.instruments(state.clientComparator, state.clientRsInverted);
        float phase = scene.lerpWrapped(state.prevAnimPhase, state.animPhase, 1);
        float cycle = state.clientActive ? (1 - Mth.cos(phase*Mth.TWO_PI)) * 0.5f : 0;
        var source = state.inputTanks[0].isEmpty() ? state.clientPreviewFluid : state.inputTanks[0].getFluid();
        scene.lamp(38, 64.5f, 4, 1, 32.04f, state.clientMode.getColorRgb());
        switch (state.clientMode) {
            case SQUEEZER -> {
                scene.moving("die", 0, -8*cycle, 0);
                scene.fluid(source, Direction.SOUTH, 33, 18, 14, 4, 45.4f);
            }
            case FERMENTER -> {
                scene.moving("columns", 0, 0, 0);
                scene.fluid(source, Direction.SOUTH, 33, 18, 14, 17+cycle, 45.4f);
            }
            case REFINERY -> {
                scene.moving("columns", 0, 0, 0);
                scene.fluid(source, Direction.SOUTH, 33, 18, 6, 16, 45.4f);
                scene.fluid(state.inputTanks[1].getFluid(), Direction.SOUTH, 41, 18, 6, 16, 45.4f);
            }
            case BOTTLING -> {
                scene.moving("nozzle", 0, -5*cycle, 0);
                scene.item(phase < 0.7f ? state.clientPreviewItemIn : state.clientPreviewItemOut,
                        40, 22, 39, 8, false);
                if (state.clientActive) scene.fluid(source, Direction.SOUTH, 39.5f, 25, 1, 7-5*cycle, 39);
            }
            case MIXER -> {
                float angle = scene.lerpWrapped(state.prevImpellerAngle, state.impellerAngle, 360);
                scene.rotate("spindle", Axis.YP, angle, 40, 0, 39);
                scene.fluid(source, Direction.SOUTH, 33, 18, 14, 11, 45.4f);
            }
        }
    }
}
