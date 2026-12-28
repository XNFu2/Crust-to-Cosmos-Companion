package com.xnfu.crust_to_cosmos.mixin;

import blusunrize.immersiveengineering.common.crafting.PotionHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.ConcurrentModificationException;
import java.util.Iterator;
import java.util.List;

/**
 * Snapshots potion recipe lists before iterating inside IE's {@link PotionHelper#applyToAllPotionRecipes}
 * to prevent {@link ConcurrentModificationException} when Netty encodes recipe sync packets while potion
 * lists are being modified/initialized.
 */
@Mixin(value = PotionHelper.class, remap = false)
public abstract class IePotionHelperMixin {

    @Redirect(
            method = "applyToAllPotionRecipes",
            at = @At(value = "INVOKE", target = "Ljava/util/List;iterator()Ljava/util/Iterator;")
    )
    private static Iterator<?> ctc$safeSnapshotIterator(List<?> list) {
        if (list == null || list.isEmpty()) {
            return List.of().iterator();
        }
        return ctc$snapshotList(list).iterator();
    }

    @Unique
    private static List<?> ctc$snapshotList(List<?> list) {
        for (int attempt = 0; attempt < 5; attempt++) {
            try {
                return new ArrayList<>(list);
            } catch (ConcurrentModificationException ignored) {
                Thread.onSpinWait();
            }
        }
        try {
            return Arrays.asList(list.toArray());
        } catch (Throwable ignored) {
            return List.of();
        }
    }
}
