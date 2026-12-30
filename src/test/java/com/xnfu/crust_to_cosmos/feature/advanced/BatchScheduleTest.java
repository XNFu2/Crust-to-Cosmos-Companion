package com.xnfu.crust_to_cosmos.feature.advanced;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BatchScheduleTest {
    @Test void roundsPerUnitBeforeMultiplying() {
        var unit = BatchSchedule.upgraded(101, 101, 2, 1, 1);
        assertEquals(96, unit.limit());
        assertEquals(new BatchSchedule(96, 86, 96L * 91), unit.batch(96));
        assertThrows(IllegalArgumentException.class, () -> unit.batch(97));
    }

    @Test void accelerationPreservesSingleJobAtPowerCeiling() {
        int power = BatchSchedule.POWER_LIMIT;
        var unit = BatchSchedule.upgraded(10, 9 * power, 2, 2, 0);
        assertEquals(1, unit.limit());
        assertEquals(9, unit.ticks());
        assertEquals(power, unit.batch(1).charge(0));
    }

    @Test void rejectsInvalidCombinations() {
        assertFalse(BatchSchedule.validUpgrades(-1, 1, 1));
        assertFalse(BatchSchedule.validUpgrades(0, 3, 0));
        assertThrows(IllegalArgumentException.class, () -> BatchSchedule.upgraded(10, 10, 2, 2, 1));
    }
}
