package com.xnfu.crust_to_cosmos.client.ftbquests;

import static com.xnfu.crust_to_cosmos.client.ftbquests.ObservationProgress.isRecorded;
import static com.xnfu.crust_to_cosmos.client.ftbquests.ObservationProgress.useServerProgress;

import org.junit.jupiter.api.Test;
public final class ObservationProgressRegression {
    @Test
    void onlyFlexibleCampaignObservationsWithDependenciesWaitForServerProgress() {
        long mill = 0x47C1035C54F5A000L;
        check(useServerProgress(mill, true, true), "separator chapter must wait for server progress");
        check(useServerProgress(0x47C1010000000000L, true, true), "first campaign group");
        check(useServerProgress(0x47C104FFFFFFFFFFL, true, true), "last campaign group");
        check(!useServerProgress(0x47C100FFFFFFFFFFL, true, true), "below campaign range");
        check(!useServerProgress(0x47C1050000000000L, true, true), "above campaign range");
        check(!useServerProgress(mill, false, true), "keep linear behavior");
        check(!useServerProgress(mill, true, false), "keep observations without dependencies");

    }

    @Test
    void ignorePredictionsAndResumeAfterProgressReset() {
        check(!isRecorded(0, 1), "allow retries while awaiting the first server update");
        check(isRecorded(1, 1), "skip synced progress even with missing prerequisites");
        check(!isRecorded(0, 1), "resume observation after team change or reset");
        check(!isRecorded(1, 2), "partial progress still needs observation");
        check(isRecorded(2, 1), "old progress above the current maximum");
        check(!isRecorded(0, 0), "invalid maximum cannot confirm progress");
    }

    private static void check(boolean result, String message) {
        if (!result) throw new AssertionError(message);
    }
}
