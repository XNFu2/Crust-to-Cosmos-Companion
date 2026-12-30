package com.xnfu.crust_to_cosmos.feature.advanced;

import java.util.function.IntPredicate;

/** One power bill for the whole batch. Charging the remainder up front prevents rounding losses. */
record BatchSchedule(int parallel, int ticks, long energy) {
    static final int PARALLEL_LIMIT = 64;
    static final int POWER_LIMIT = 1_048_576;

    BatchSchedule {
        if (parallel < 1 || parallel > parallelLimit(2) || ticks < 1 || energy < 1
                || energy > (long) POWER_LIMIT * ticks) throw new IllegalArgumentException("Invalid batch");
    }

    static int parallelLimit(int parallelUpgrades) {
        return PARALLEL_LIMIT + 16 * parallelUpgrades;
    }

    static boolean validUpgrades(int parallel, int speed, int efficiency) {
        return parallel >= 0 && parallel <= 2 && speed >= 0 && speed <= 2
                && efficiency >= 0 && efficiency <= 2 && parallel + speed + efficiency <= 4;
    }

    record Unit(int ticks, int energy, int limit) {
        BatchSchedule batch(int count) {
            if (count > limit) throw new IllegalArgumentException("Batch exceeds unit limit");
            return new BatchSchedule(count, ticks, (long) energy * count);
        }
    }

    static Unit upgraded(int ticks, int energy, int parallel, int speed, int efficiency) {
        if (!validUpgrades(parallel, speed, efficiency)) throw new IllegalArgumentException("Invalid upgrades");
        int discounted = (int) Math.ceilDiv((long) energy * (100 - 10 * efficiency), 100);
        int accelerated = (int) Math.ceilDiv((long) ticks * (100 - 15 * speed), 100);
        // Ease off acceleration only as far as one unit needs. Never rescue an invalid base recipe.
        int duration = Math.min(ticks, Math.max(accelerated, Math.ceilDiv(discounted, POWER_LIMIT)));
        return new Unit(duration, discounted, powerLimitedCount(duration, discounted, parallel));
    }

    static int powerLimitedCount(int ticks, int unitEnergy) {
        return powerLimitedCount(ticks, unitEnergy, 0);
    }

    private static int powerLimitedCount(int ticks, int unitEnergy, int parallel) {
        return (int) Math.min(parallelLimit(parallel), (long) ticks * POWER_LIMIT / unitEnergy);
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
