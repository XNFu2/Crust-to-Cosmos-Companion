package com.xnfu.crust_to_cosmos.feature.worldgen;

import com.xnfu.crust_to_cosmos.feature.worldgen.VeinPalette.Host;
import com.xnfu.crust_to_cosmos.feature.worldgen.VeinPalette.Ore;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VeinPaletteTest {
    private static final Host<String> STONE = new Host<>("stone", List.of(new Ore<>("coal", 43), new Ore<>("iron", 7)));

    @Test
    void skippingNeighborChunksSectionsAndNonHostsCannotShiftOtherRolls() {
        long seed = 0x342531c4ad829ff2L;
        int[] full = new int[9 * 4096];
        for (int i = 0; i < full.length; i++) {
            full[i] = VeinPalette.rollAt(seed, position(i), 0.3);
        }
        int changesWithSeed = 0;
        for (int i = full.length - 1; i >= 0; i--) {
            if (i / 4096 == 3 || i % 7 == 0 || i < 4096) continue;
            long position = position(i);
            assertEquals(full[i], VeinPalette.rollAt(seed, position, 0.3));
            if (full[i] != VeinPalette.rollAt(seed + 1, position, 0.3)) changesWithSeed++;
        }
        assertTrue(changesWithSeed > 1000);
    }

    // Nine adjacent sections crossing both horizontal axes at negative Y, packed as BlockPos.asLong.
    private static long position(int index) {
        int section = index / 4096;
        int x = (section % 3 - 1) * 16 + (index & 15);
        int z = (section / 3 - 1) * 16 + (index >> 4 & 15);
        int y = -64 + (index >> 8 & 15);
        return ((x & 0x3ffffffL) << 38) | ((z & 0x3ffffffL) << 12) | (y & 4095L);
    }

    @Test
    void densityGateDoesNotBiasOrRerollThePercentageTable() {
        int accepted = 0;
        int coal = 0;
        for (int i = 0; i < 9 * 4096; i++) {
            long pos = position(i);
            int always = VeinPalette.rollAt(12345, pos, 1);
            assertTrue(always >= 0 && always < 100);
            int roll = VeinPalette.rollAt(12345, pos, 0.3);
            if (roll < 0) continue;
            assertEquals(always, roll);
            accepted++;
            if ("coal".equals(STONE.pick(roll))) coal++;
        }
        assertEquals(0.3, accepted / (9.0 * 4096), 0.015);
        assertEquals(0.43, (double) coal / accepted, 0.025);
    }

    @Test
    void exactSharesLeaveUnassignedRockAndRespectHost() {
        var deep = new Host<>("deepslate", List.of(new Ore<>("iron", 100)));
        var palette = new VeinPalette<>(List.of(STONE, deep));
        assertNull(palette.find("dirt"));
        assertNull(palette.find("coal"));
        for (int roll = 0; roll < 100; roll++) {
            assertEquals(roll < 43 ? "coal" : roll < 50 ? "iron" : null, palette.find("stone").pick(roll));
            assertEquals("iron", palette.find("deepslate").pick(roll));
        }
    }

    @Test
    void rejectEmptyDuplicateAndSelfReplacingTables() {
        assertThrows(IllegalArgumentException.class, () -> new VeinPalette<>(List.of()));
        assertThrows(IllegalArgumentException.class, () -> new VeinPalette<>(List.of(new Host<>("stone", List.of()))));
        assertThrows(IllegalArgumentException.class, () -> new VeinPalette<>(List.of(STONE, STONE)));
        var duplicate = new Host<>("stone", List.of(new Ore<>("coal", 1), new Ore<>("coal", 2)));
        assertThrows(IllegalArgumentException.class, () -> new VeinPalette<>(List.of(duplicate)));
        var replacementIsHost = new Host<>("iron", List.of(new Ore<>("gold", 1)));
        assertThrows(IllegalArgumentException.class, () -> new VeinPalette<>(List.of(STONE, replacementIsHost)));
    }

    @Test
    void rejectInvalidWeightsWithoutIntegerOverflow() {
        for (int weight : new int[]{-1, 0, 58, 101, Integer.MAX_VALUE}) {
            var invalid = new Host<>("stone", List.of(new Ore<>("coal", 43), new Ore<>("iron", weight)));
            assertThrows(IllegalArgumentException.class, () -> new VeinPalette<>(List.of(invalid)));
        }
    }
}
