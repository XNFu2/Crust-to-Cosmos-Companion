package com.xnfu.crust_to_cosmos.feature.flint;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FlintDurabilityTest {
    private static final int MAX = FlintDurability.MAX_DURABILITY;

    @Test void maxDurabilityMatchesStoneTier() {
        assertEquals(131, MAX);
    }

    @Test void eachShardRestores48() {
        assertEquals(48, FlintDurability.REPAIR_PER_SHARD);
    }

    @Test void normalWearConsumesOnePoint() {
        assertEquals(1, FlintDurability.damageAfterLoss(0, MAX, 1));
        assertEquals(130, FlintDurability.damageAfterLoss(129, MAX, 1));
    }

    @Test void hitAtLastDurabilityClampsAtMaxInsteadOfBreaking() {
        assertEquals(MAX, FlintDurability.damageAfterLoss(MAX - 1, MAX, 1));
    }

    @Test void toolBreakingHitDoesNotOverflow() {
        assertEquals(MAX, FlintDurability.damageAfterLoss(MAX - 2, MAX, 7));
    }

    @Test void brokenToolCannotDropBelowZeroDurability() {
        assertEquals(MAX, FlintDurability.damageAfterLoss(MAX, MAX, 1));
        assertEquals(MAX, FlintDurability.damageAfterLoss(MAX, MAX, 100));
    }

    @Test void unbreakingPartialReductionUsesReducedLoss() {
        assertEquals(130, FlintDurability.damageAfterLoss(129, MAX, 1));
        assertEquals(MAX, FlintDurability.damageAfterLoss(130, MAX, 1));
    }

    @Test void unbreakingNegatingLossLeavesDamageUnchanged() {
        assertEquals(129, FlintDurability.damageAfterLoss(129, MAX, 0));
        assertEquals(MAX, FlintDurability.damageAfterLoss(MAX, MAX, 0));
    }

    @Test void damageNeverGoesNegative() {
        assertEquals(0, FlintDurability.damageAfterLoss(0, MAX, -5));
    }

    @Test void repairRestores48PerShard() {
        assertEquals(83, FlintDurability.repairAfter(131, 1));
        assertEquals(35, FlintDurability.repairAfter(131, 2));
        assertEquals(0, FlintDurability.repairAfter(130, 3));
    }

    @Test void repairClampsAtFullDurability() {
        assertEquals(0, FlintDurability.repairAfter(48, 1));
        assertEquals(0, FlintDurability.repairAfter(1, 1));
        assertEquals(0, FlintDurability.repairAfter(0, 1));
    }
}
