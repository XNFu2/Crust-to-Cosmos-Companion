package com.xnfu.crust_to_cosmos.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.llamalad7.mixinextras.sugar.Local;
import com.xnfu.crust_to_cosmos.client.ftbquests.ObservationProgress;
import dev.ftb.mods.ftbquests.client.ObservationClientHandler;
import dev.ftb.mods.ftbquests.quest.ProgressionMode;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.TeamData;
import dev.ftb.mods.ftbquests.quest.task.ObservationTask;
import dev.ftb.mods.ftbquests.quest.task.Task;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** FTB Quests 2101.1.42 can record an observation before its dependencies allow completion. */
@Mixin(value = ObservationClientHandler.class, remap = false)
public abstract class FtbObservationClientMixin {
    @Unique
    private static boolean ctc$useServerProgress(Task task) {
        Quest quest = task.getQuest();
        return ObservationProgress.useServerProgress(quest.getChapter().id,
                quest.getProgressionMode() == ProgressionMode.FLEXIBLE, quest.hasDependencies());
    }

    // Only change the task check (the first check is its parent), before both retries and the HUD.
    @ModifyExpressionValue(
            method = "tick(Lnet/minecraft/client/Minecraft;)V",
            at = @At(value = "INVOKE", ordinal = 1,
                    target = "Ldev/ftb/mods/ftbquests/quest/TeamData;isCompleted(Ldev/ftb/mods/ftbquests/quest/QuestObject;)Z"))
    private boolean ctc$skipRecordedObservation(boolean completed, @Local TeamData team, @Local ObservationTask task) {
        return completed || (ctc$useServerProgress(task)
                && ObservationProgress.isRecorded(team.getProgress(task), task.getMaxProgress()));
    }

    // Suppress only the local prediction. FTBQ still submits, sets its retry deadline and resets
    // the timer. UpdateTaskProgressMessage supplies the server value even before completion.
    @WrapWithCondition(
            method = "tick(Lnet/minecraft/client/Minecraft;)V",
            at = @At(value = "INVOKE",
                    target = "Ldev/ftb/mods/ftbquests/quest/TeamData;addProgress(Ldev/ftb/mods/ftbquests/quest/task/Task;J)V"))
    private boolean ctc$allowPrediction(TeamData team, Task task, long amount) {
        return !ctc$useServerProgress(task);
    }
}
