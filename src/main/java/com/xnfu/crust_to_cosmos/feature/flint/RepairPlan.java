package com.xnfu.crust_to_cosmos.feature.flint;

import java.util.function.IntUnaryOperator;

/** A positive slot value describes a tool's damage. Each occupied shard slot pays one shard and restores 48. */
record RepairPlan(int toolSlot, int damage) {
    static final int EMPTY = -1;
    static final int SHARD = -2;
    static final int INVALID = -3;

    static RepairPlan find(int size, IntUnaryOperator inspect) {
        int tool = -1;
        int damage = 0;
        int shards = 0;
        for (int i = 0; i < size; i++) {
            int slot = inspect.applyAsInt(i);
            if (slot == EMPTY) continue;
            if (slot == SHARD) {
                shards++;
            } else if (slot > 0 && tool < 0) {
                tool = i;
                damage = slot;
            } else {
                return null;
            }
        }
        return tool < 0 || shards == 0
                ? null
                : new RepairPlan(tool, FlintDurability.repairAfter(damage, shards));
    }
}
