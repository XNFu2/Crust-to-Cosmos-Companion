package com.xnfu.crust_to_cosmos.client.ieext;

import com.xnfu.crust_to_cosmos.client.multiblock.MachineRenderer;
import com.xnfu.crust_to_cosmos.feature.ieext.capacitor.HvCapacitorState;
import com.xnfu.crust_to_cosmos.feature.ieext.capacitor.HvCapacitorStructure;
import net.minecraft.util.Mth;

public final class HvCapacitorBankRenderer extends MachineRenderer<HvCapacitorState> {
    public HvCapacitorBankRenderer() {
        super(HvCapacitorStructure.INSTANCE);
    }

    @Override
    protected void renderMachine(HvCapacitorState state, Scene scene) {
        scene.instruments(state.clientComparator, state.clientRsInverted);
        int charged = Math.round(Mth.clamp(state.smoothFillRatio, 0, 1)*12);
        for (int i = 0; i < 12; i++) {
            int color = i >= charged ? 0xff342e2c : i < 3 ? 0xffb95d35 : i < 7 ? 0xffdfac4e : 0xff78a761;
            scene.lamp(18.4f + (i/4)*32 + (i%4)*3, 21, 2.2f, 6, 46, color);
        }
    }
}
