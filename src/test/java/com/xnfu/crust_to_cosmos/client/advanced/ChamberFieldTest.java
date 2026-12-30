package com.xnfu.crust_to_cosmos.client.advanced;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ChamberFieldTest {
    @Test void rendererRespectsSettingsAndDistance() {
        assertEquals(0, ChamberField.detail(false, false, false, 0));
        assertEquals(0, ChamberField.detail(true, true, false, 0));
        assertEquals(0, ChamberField.detail(true, false, false, 36 * 36));
        assertEquals(1, ChamberField.detail(true, false, true, 0));
        assertEquals(1, ChamberField.detail(true, false, false, 24 * 24));
        assertEquals(2, ChamberField.detail(true, false, false, 23 * 23));
    }

    @Test void motionStaysInTheGapsAndWithinTheQuadBudget() {
        for (int quality = 0; quality <= 2; quality++) {
            for (int frame = 0; frame < 320; frame++) {
                float phase = frame / 320f;
                int[] strips = new int[2];
                ChamberField.separator((x, y, z, u, v, w, h, rgb, alpha) -> {
                    ++strips[0];
                    assertTrue(Math.abs(x) < 2.5 && Math.abs(u) < 2.5 && Math.abs(z) > 2.5 && Math.abs(z) < 3.5);
                    assertTrue(z == w && Math.min(y, v) >= 3 && Math.max(y, v) + h < 5);
                    assertTrue((u - x) * z > 0);
                }, quality, phase);
                ChamberField.tower((x, y, z, u, v, w, h, rgb, alpha) -> {
                    ++strips[1];
                    assertTrue(Math.hypot(x, z) < 1.5 && Math.hypot(u, w) < 1.5);
                    assertTrue(x*u + z*w > 1 && y >= 5 && v + h < 9);
                }, quality, phase);
                assertEquals(quality * 8, strips[0]);
                assertTrue(switch (quality) {
                    case 0 -> strips[1] == 0;
                    case 1 -> strips[1] >= 30 && strips[1] <= 32;
                    default -> strips[1] >= 68 && strips[1] <= 72;
                });
            }
        }
    }
}
