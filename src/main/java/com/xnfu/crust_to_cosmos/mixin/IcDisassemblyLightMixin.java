package com.xnfu.crust_to_cosmos.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.lighting.ChunkSkyLightSources;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** ScalableLux can omit vanilla sky sources. Keep IC's subsequent lightEngine.checkBlock call. */
@Pseudo
@Mixin(targets = "com.immersiveconvergence.api.multiblock.process.QueueProcessor", remap = false)
public abstract class IcDisassemblyLightMixin {
    @WrapOperation(method = "refreshLight", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/lighting/ChunkSkyLightSources;update(Lnet/minecraft/world/level/BlockGetter;III)Z"))
    private static boolean ctc$updateIfPresent(ChunkSkyLightSources sources, BlockGetter level,
                                               int x, int y, int z, Operation<Boolean> update) {
        return sources != null && update.call(sources, level, x, y, z);
    }
}
