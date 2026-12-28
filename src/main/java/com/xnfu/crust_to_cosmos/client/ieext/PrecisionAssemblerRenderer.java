package com.xnfu.crust_to_cosmos.client.ieext;

import com.xnfu.crust_to_cosmos.client.multiblock.MachineRenderer;
import com.xnfu.crust_to_cosmos.feature.ieext.assembler.PrecisionAssemblerState;
import com.xnfu.crust_to_cosmos.feature.ieext.assembler.PrecisionAssemblerStructure;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;

public final class PrecisionAssemblerRenderer extends MachineRenderer<PrecisionAssemblerState> {
    public PrecisionAssemblerRenderer() {
        super(PrecisionAssemblerStructure.INSTANCE);
    }

    @Override
    protected void renderMachine(PrecisionAssemblerState state, Scene scene) {
        scene.instruments(state.clientComparator, state.clientRsInverted);
        float phase = scene.lerpWrapped(state.prevAnimPhase, state.animPhase, 1);
        for (int i = 0; i < 2; i++) {
            float angle = (phase + i*0.5f) * Mth.TWO_PI;
            float x = state.clientActive ? Mth.sin(angle)*5 : 0;
            float drop = state.clientActive ? Math.max(0, Mth.cos(angle))*2 : 0;
            scene.moving(i == 0 ? "carriage0" : "carriage1", x, 0, 0);
            scene.moving(i == 0 ? "head0" : "head1", x, -drop, 0);
        }
        if (state.clientActive) {
            scene.item(phase < 0.55f ? state.clientPreviewIn : state.clientPreviewOut,
                    20 + phase*40, 18.5f, 54, 7, true);
        }
        var fluid = state.fluidTank.getFluid();
        scene.fluid(fluid, Direction.SOUTH, 4, 18, 8,
                12f * fluid.getAmount() / PrecisionAssemblerState.TANK_CAPACITY, 62);
    }
}
