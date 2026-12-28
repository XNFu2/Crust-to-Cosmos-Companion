package com.xnfu.crust_to_cosmos.client.oreprocessor;

import com.xnfu.crust_to_cosmos.client.multiblock.MachineRenderer;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.multiblock.OreProcessorState;
import com.xnfu.crust_to_cosmos.feature.oreprocessor.multiblock.OreProcessorStructure;
import com.mojang.math.Axis;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;

public final class OreProcessorRenderer extends MachineRenderer<OreProcessorState> {
    public OreProcessorRenderer() {
        super(OreProcessorStructure.INSTANCE);
    }

    @Override
    protected void renderMachine(OreProcessorState state, Scene scene) {
        scene.instruments(state.clientComparator, state.clientRsInverted);
        float drum = scene.lerpWrapped(state.prevDrumAngle, state.drumAngle, 360);
        float rotor = scene.lerpWrapped(state.prevCentrifugeAngle, state.centrifugeAngle, 360);
        float lift = Mth.lerp(scene.partial(), state.prevElectrodeLift, state.electrodeLift);
        float heat = Mth.lerp(scene.partial(), state.prevHeatGlow, state.heatGlow);
        scene.rotate("mill", Axis.XP, drum, 120,48,128);
        scene.rotate("agitator", Axis.YP, rotor, 40,0,135);
        scene.moving("electrode", 0, 6*lift, 0);
        if (heat > 0.02f) {
            scene.lamp(194,34,12,6+heat*3,141,(Math.round(220*heat) << 24) | 0x00ee6f23);
        }
        if (state.clientActive && state.clientTotalTicks > 0) {
            float fraction = Mth.clamp((float) state.clientProgress/state.clientTotalTicks, 0, 1);
            scene.lamp(116,16.5f,8*fraction,1,144.04f,0xffdda24c);
        }
        for (int i = 0; i < OreProcessorState.INPUT_TANK_COUNT; i++) {
            var tank = state.inputTanks[i];
            if (!tank.isEmpty()) {
                int z = OreProcessorStructure.FLUID_INPUTS.get(i).getZ()*16;
                scene.fluid(tank.getFluid(), Direction.WEST, z+3,34,10,
                        12f*tank.getFluidAmount()/tank.getCapacity(),2);
            }
        }
    }
}
