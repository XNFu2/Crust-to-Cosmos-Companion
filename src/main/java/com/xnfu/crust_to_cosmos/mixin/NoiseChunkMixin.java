package com.xnfu.crust_to_cosmos.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.level.levelgen.NoiseChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Vanilla's giant iron and copper veins bypass biome feature removal. */
@Mixin(NoiseChunk.class)
public abstract class NoiseChunkMixin {
    // In 1.21.1 this check only adds OreVeinifier to the material rules, after the aquifer.
    // Leave the settings themselves intact for other consumers and custom planet generators.
    @ModifyExpressionValue(
            method = "<init>",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/levelgen/NoiseGeneratorSettings;oreVeinsEnabled()Z"),
            require = 1, allow = 1)
    private boolean ctc$disableVanillaOreVeins(boolean original) {
        return false;
    }
}
