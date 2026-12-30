package com.xnfu.crust_to_cosmos.mixin;

import com.google.gson.JsonElement;
import com.xnfu.crust_to_cosmos.compat.BrandonMultiblockFilter;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.Map;

@Pseudo
@Mixin(targets = "com.brandon3055.brandonscore.multiblock.MultiBlockManager", remap = false)
abstract class BrandonMultiBlockManagerMixin {
    @ModifyVariable(
            method = "apply(Ljava/util/Map;Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)V",
            at = @At("HEAD"), argsOnly = true, index = 1, remap = false)
    private Map<ResourceLocation, JsonElement> ctc$filterDefinitions(Map<ResourceLocation, JsonElement> definitions) {
        return BrandonMultiblockFilter.filter(definitions);
    }
}
