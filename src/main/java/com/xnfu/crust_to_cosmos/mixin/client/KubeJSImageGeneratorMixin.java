package com.xnfu.crust_to_cosmos.mixin.client;

import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Caps the number of entries rendered into animated tag GIFs by KubeJS's local web server
 * ({@code /img/{size}/*-tag/...}). Without a cap, huge tags such as {@code #minecraft:mineable/pickaxe}
 * force thousands of off-screen item renders and multi-megabyte GIF encoding on the client render thread,
 * freezing the client for tens of seconds when tools like the ProbeJS VS Code extension request tag icons.
 */
@Pseudo
@Mixin(targets = "dev.latvian.mods.kubejs.web.local.client.ImageGenerator", remap = false)
public abstract class KubeJSImageGeneratorMixin {

    @Unique
    private static final int CTC$MAX_TAG_GIF_FRAMES = 32;

    @Redirect(
            method = {
                    "itemTag(Ldev/latvian/mods/kubejs/web/KJSHTTPRequest;)Ldev/latvian/apps/tinyserver/http/response/HTTPResponse;",
                    "blockTag(Ldev/latvian/mods/kubejs/web/KJSHTTPRequest;)Ldev/latvian/apps/tinyserver/http/response/HTTPResponse;",
                    "fluidTag(Ldev/latvian/mods/kubejs/web/KJSHTTPRequest;)Ldev/latvian/apps/tinyserver/http/response/HTTPResponse;"
            },
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/core/HolderSet$Named;iterator()Ljava/util/Iterator;"
            )
    )
    private static <T> Iterator<Holder<T>> ctc$capTagGifFrames(HolderSet.Named<T> tag) {
        int size = tag.size();
        if (size <= CTC$MAX_TAG_GIF_FRAMES) {
            return tag.iterator();
        }
        List<Holder<T>> sampled = new ArrayList<>(CTC$MAX_TAG_GIF_FRAMES);
        for (int i = 0; i < CTC$MAX_TAG_GIF_FRAMES; i++) {
            int index = (int) ((long) i * size / CTC$MAX_TAG_GIF_FRAMES);
            sampled.add(tag.get(index));
        }
        return sampled.iterator();
    }
}
