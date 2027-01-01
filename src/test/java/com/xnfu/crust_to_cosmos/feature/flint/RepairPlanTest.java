package com.xnfu.crust_to_cosmos.feature.flint;

import org.junit.jupiter.api.Test;
import static com.xnfu.crust_to_cosmos.feature.flint.RepairPlan.*;
import static org.junit.jupiter.api.Assertions.*;

class RepairPlanTest {
    private static RepairPlan plan(int... slots) {
        return find(slots.length, i -> slots[i]);
    }

    @Test void oneShardRestores48() { assertEquals(new RepairPlan(1, 47), plan(SHARD, 95)); }
    @Test void exact48LeavesFullDurability() { assertEquals(new RepairPlan(1, 0), plan(SHARD, 48)); }
    @Test void brokenToolCanBeRepaired() { assertEquals(new RepairPlan(1, 83), plan(SHARD, 131)); }
    @Test void twoShardsRestore96() { assertEquals(new RepairPlan(0, 34), plan(130, SHARD, SHARD)); }
    @Test void excessShardsAreStillConsumedAndClamped() {
        assertEquals(new RepairPlan(0, 0), plan(1, SHARD, SHARD, SHARD));
        assertEquals(new RepairPlan(0, 0), plan(131, SHARD, SHARD, SHARD));
    }
    @Test void scatteredIngredients() {
        assertEquals(new RepairPlan(4, 0), plan(EMPTY, SHARD, EMPTY, EMPTY, 73, SHARD, EMPTY, SHARD, EMPTY));
    }
    @Test void clamp() { assertEquals(new RepairPlan(0, 0), plan(1, SHARD)); }
    @Test void fullTool() { assertNull(plan(0, SHARD)); }
    @Test void noTool() { assertNull(plan(EMPTY, SHARD)); }
    @Test void noShard() { assertNull(plan(EMPTY, 45)); }
    @Test void unrelated() { assertNull(plan(SHARD, 7, INVALID)); }
    @Test void twoTools() { assertNull(plan(15, SHARD, 15)); }
    @Test void fullToolWithManyShards() { assertNull(plan(0, SHARD, SHARD, SHARD)); }
}
