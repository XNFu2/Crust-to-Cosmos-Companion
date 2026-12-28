package com.xnfu.crust_to_cosmos.feature.advanced;

import java.util.function.IntPredicate;

/** One power bill for the whole batch. Charging the remainder up front prevents rounding losses. */
record BatchSchedule(int parallel, int ticks, long energy) {
    static final int PARALLEL_LIMIT = 64;
    static final int POWER_LIMIT = 1_048_576;

    BatchSchedule {
        if (parallel < 1 || parallel > PARALLEL_LIMIT || ticks < 1 || energy < 1
                || energy > (long) POWER_LIMIT * ticks) throw new IllegalArgumentException("Invalid batch");
    }

    static int powerLimitedCount(int ticks, int unitEnergy) {
        return (int) Math.min(PARALLEL_LIMIT, (long) ticks * POWER_LIMIT / unitEnergy);
    }

    int charge(int progress) {
        if (progress >= ticks) return 0;
        return (int) (energy / ticks + (progress < energy % ticks ? 1 : 0));
    }

    static int largestFitting(int upper, IntPredicate fits) {
        if (upper <= 0 || fits.test(upper)) return upper;
        int lower = 0;
        --upper;
        while (lower < upper) {
            int mid = (lower + upper + 1) / 2;
            if (fits.test(mid)) lower = mid;
            else upper = mid - 1;
        }
        return lower;
    }
}
