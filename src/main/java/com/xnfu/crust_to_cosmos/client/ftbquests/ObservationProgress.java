package com.xnfu.crust_to_cosmos.client.ftbquests;

/** Stateless so team switches, resets and initial team sync all use the current progress. */
public final class ObservationProgress {
    private ObservationProgress() {}

    public static boolean useServerProgress(long chapterId, boolean flexible, boolean hasDependencies) {
        // The CTC campaign generator reserves the top 24 bits for the chapter group.
        long group = chapterId >>> 40;
        return group >= 0x47C101 && group <= 0x47C104 && flexible && hasDependencies;
    }

    public static boolean isRecorded(long progress, long maximum) {
        return maximum > 0 && progress >= maximum;
    }
}
