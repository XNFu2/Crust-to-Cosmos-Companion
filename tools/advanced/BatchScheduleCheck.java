package com.xnfu.crust_to_cosmos.feature.advanced;

import java.util.Random;

/** Plain JDK 21 checks for production batch math. No Minecraft bootstrap or world access. */
public final class BatchScheduleCheck {
    private static void reject(int parallel, int ticks, long energy) {
        try {
            new BatchSchedule(parallel, ticks, energy);
            throw new AssertionError("Accepted invalid schedule " + parallel + "/" + ticks + "/" + energy);
        } catch (IllegalArgumentException expected) {
            // Corrupt or oversized schedules must be rejected when read.
        }
    }

    public static void main(String[] args) {
        reject(0, 1, 1);
        reject(97, 1, 1);
        reject(1, 0, 1);
        reject(1, 1, 0);
        reject(1, 2, 2L * BatchSchedule.POWER_LIMIT + 1);
        int cases = 0;
        for (int upper = 0; upper <= 96; upper++) {
            for (int limit = 0; limit <= 96; limit++) {
                final int ceiling = limit;
                int[] calls = {0};
                int count = BatchSchedule.largestFitting(upper, n -> {
                    calls[0]++;
                    return n <= ceiling;
                });
                if (count != Math.min(upper, limit) || calls[0] > 8) throw new AssertionError("Output fit");
                ++cases;
            }
        }
        for (int p = 0; p <= 2; p++) {
            for (int s = 0; s <= 2; s++) {
                for (int e = 0; e <= 2; e++) {
                    if (BatchSchedule.validUpgrades(p, s, e) != (p + s + e <= 4))
                        throw new AssertionError("Upgrade validation");
                    if (p + s + e > 4) continue;
                    for (int ticks : new int[]{1, 7, 100, 101, 2048, Integer.MAX_VALUE}) {
                        long budget = (long) ticks * BatchSchedule.POWER_LIMIT;
                        for (int energy : new int[]{1, 101, (int) Math.min(Integer.MAX_VALUE, budget)}) {
                            var unit = BatchSchedule.upgraded(ticks, energy, p, s, e);
                            long discounted = energy - (long) energy * e / 10;
                            long duration = Math.max(ticks - (long) ticks * 15 * s / 100,
                                    (discounted - 1) / BatchSchedule.POWER_LIMIT + 1);
                            int limit = (int) Math.min(64 + 16 * p, duration * BatchSchedule.POWER_LIMIT / discounted);
                            var batch = unit.batch(limit);
                            if (unit.limit() != limit || batch.ticks() != duration || batch.energy() != discounted * limit
                                    || batch.charge(0) > BatchSchedule.POWER_LIMIT) throw new AssertionError("Upgrade math");
                            ++cases;
                        }
                    }
                }
            }
        }
        var rng = new Random(0x435443);
        for (int i = 0; i < 10_000; i++) {
            int ticks = rng.nextInt(1, 4001);
            int unit = rng.nextInt(1, 4_000_001);
            int count = BatchSchedule.powerLimitedCount(ticks, unit);
            long budget = (long) BatchSchedule.POWER_LIMIT * ticks;
            if (count > 64 || (count < 64 && (long) (count + 1) * unit <= budget)) throw new AssertionError("Clamp");
            if (count == 0) continue;
            long total = (long) unit * count;
            var bill = new BatchSchedule(count, ticks, total);
            long paid = 0;
            for (int progress = 0; progress < ticks; ++progress) {
                int charge = bill.charge(progress);
                long due = total / ticks + (progress < total % ticks ? 1 : 0);
                if (charge != due || charge > BatchSchedule.POWER_LIMIT) throw new AssertionError("Charge");
                paid += charge;
            }
            if (paid != total || bill.charge(ticks) != 0) throw new AssertionError("Rounding");
            ++cases;
        }
        if (BatchSchedule.powerLimitedCount(Integer.MAX_VALUE, Integer.MAX_VALUE) != 64
                || BatchSchedule.powerLimitedCount(1, Integer.MAX_VALUE) != 0) throw new AssertionError("Overflow");
        System.out.println("BatchSchedule OK, " + cases + " fit/power checks plus integer limits and 5 rejections");
    }
}
