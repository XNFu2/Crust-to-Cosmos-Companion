package com.xnfu.crust_to_cosmos.client.ieext;

import com.xnfu.crust_to_cosmos.client.multiblock.MachineRenderer;
import com.xnfu.crust_to_cosmos.feature.ieext.press.HeavyPressState;
import com.xnfu.crust_to_cosmos.feature.ieext.press.HeavyPressStructure;
import net.minecraft.util.Mth;

public final class HeavyMetalPressRenderer extends MachineRenderer<HeavyPressState> {
    public HeavyMetalPressRenderer() {
        super(HeavyPressStructure.INSTANCE);
    }

    private static final String[] RAMS = {"ram0", "ram1", "ram2", "ram3", "ram4",
            "ram5", "ram6", "ram7", "ram8", "ram9"};

    @Override
    protected void renderMachine(HeavyPressState state, Scene scene) {
        scene.instruments(state.clientComparator, state.clientRsInverted);
        float phase = scene.lerpWrapped(state.prevClientAnimPhase, state.clientAnimPhase, 1);
        for (int i = 0; i < RAMS.length; i++) {
            boolean striking = state.clientActive && (state.clientStationMask & (1 << i)) != 0;
            float time = (phase + i * 0.13f) % 1;
            float drop = striking ? 3 * stroke(time) : 0;
            scene.moving(RAMS[i], 0, -drop, 0);
            // The compact sync contains one actual workpiece, never duplicate it onto other dies.
            if (i == state.clientPreviewStation && striking) {
                float x = 24 + i * 16;
                scene.item(state.clientMoldPreview, x, 24-drop, 55, 8, true);
                scene.item(time < 0.35f ? state.clientInputPreview : state.clientOutputPreview,
                        x, 20.5f, 55, 7, true);
            }
        }
    }

    private static float stroke(float t) {
        if (t < 0.24f) return Mth.square(t / 0.24f);
        if (t < 0.36f) return 1;
        return Math.max(0, 1 - (t-0.36f)/0.44f);
    }
}
