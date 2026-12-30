package com.xnfu.crust_to_cosmos.mixin;

import net.neoforged.fml.loading.LoadingModList;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/**
 * Guards optional mod-compat mixins so they only apply when the target mod is installed.
 */
public final class CtcMixinPlugin implements IMixinConfigPlugin {

    private static boolean isModLoaded(String modId) {
        LoadingModList mods = LoadingModList.get();
        return mods != null && mods.getModFileById(modId) != null;
    }

    @Override
    public void onLoad(String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (mixinClassName.endsWith(".BrandonMultiBlockManagerMixin")) {
            return isModLoaded("brandonscore");
        }
        if (mixinClassName.endsWith(".FtbObservationClientMixin")) {
            return isModLoaded("ftbquests");
        }
        if (mixinClassName.endsWith(".KubeJSImageGeneratorMixin")) {
            return isModLoaded("kubejs");
        }
        if (mixinClassName.endsWith(".XaeroMapElementHandlerMixin")
                || mixinClassName.endsWith(".XaeroWorldMapSessionMixin")
                || mixinClassName.endsWith(".XaeroGuiMapMixin")) {
            return isModLoaded("xaeroworldmap");
        }
        if (mixinClassName.endsWith(".XaeroSupportMinimapMixin")) {
            return isModLoaded("xaeroworldmap") && isModLoaded("xaerominimap");
        }
        if (mixinClassName.endsWith(".XaeroMinimapMixin")
                || mixinClassName.endsWith(".XaeroMinimapConfigCommonMixin")
                || mixinClassName.endsWith(".XaeroMinimapConfigClientMixin")
                || mixinClassName.endsWith(".XaeroMinimapOverlaysSettingsMixin")) {
            return isModLoaded("xaerominimap");
        }
        if (mixinClassName.endsWith(".IePotionHelperMixin")
                || mixinClassName.endsWith(".IeManualScreenMixin")
                || mixinClassName.endsWith(".IeClickableListMixin")) {
            return isModLoaded("immersiveengineering");
        }
        return true;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
