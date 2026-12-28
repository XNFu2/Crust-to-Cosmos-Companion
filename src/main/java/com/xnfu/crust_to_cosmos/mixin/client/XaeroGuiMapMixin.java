package com.xnfu.crust_to_cosmos.mixin.client;

import com.xnfu.crust_to_cosmos.compat.xaero.worldmap.IgVeinFilterOverlay;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import xaero.map.MapProcessor;
import xaero.map.gui.GuiMap;
import xaero.map.world.MapDimension;
import xaero.map.world.MapWorld;

/**
 * Mounts a single lightweight vein-layer toggle/filter button and collapsible filter panel on Xaero's GuiMap.
 * Positioned in the top-right safe margin to avoid overlapping XaeroPlus, ftbxaerocompat, and Xaero's own toolbar buttons.
 */
@Mixin(value = GuiMap.class, remap = false)
public abstract class XaeroGuiMapMixin extends Screen {

    @Shadow
    private MapProcessor mapProcessor;

    @Unique
    private final IgVeinFilterOverlay ctc$veinOverlay = new IgVeinFilterOverlay();

    protected XaeroGuiMapMixin(Component title) {
        super(title);
    }

    @Inject(method = "init", at = @At("RETURN"))
    private void ctc$initVeinFilterControls(CallbackInfo ci) {
        int btnWidth = 56;
        int btnHeight = 18;
        // Top-right area cleanly below Xaero's N/E/S/W compass, avoiding XaeroPlus, FTB, and dimension label
        int btnX = Math.max(8, this.width - btnWidth - 6);
        int btnY = 28;

        Button toggleBtn = Button.builder(
                Component.translatable("veinmap.crust_to_cosmos.ui.button"),
                b -> ctc$veinOverlay.toggleOpen()
        ).bounds(btnX, btnY, btnWidth, btnHeight).build();

        this.addRenderableWidget(toggleBtn);
        ctc$veinOverlay.init(this.width, btnX + btnWidth, btnY + btnHeight + 4);
    }

    @Inject(method = "render", at = @At("RETURN"))
    private void ctc$renderVeinOverlay(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTicks, CallbackInfo ci) {
        if (!ctc$veinOverlay.isOpen()) {
            return;
        }
        ResourceLocation activeDim = ctc$resolveCurrentMapDimension();
        ctc$veinOverlay.render(guiGraphics, mouseX, mouseY, partialTicks, activeDim);
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void ctc$onMouseClicked(double mouseX, double mouseY, int button, CallbackInfoReturnable<Boolean> cir) {
        if (ctc$veinOverlay.isOpen() && ctc$veinOverlay.mouseClicked(mouseX, mouseY, button)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void ctc$onKeyPressed(int keyCode, int scanCode, int modifiers, CallbackInfoReturnable<Boolean> cir) {
        if (ctc$veinOverlay.isOpen() && ctc$veinOverlay.keyPressed(keyCode, scanCode, modifiers)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "charTyped", at = @At("HEAD"), cancellable = true)
    private void ctc$onCharTyped(char codePoint, int modifiers, CallbackInfoReturnable<Boolean> cir) {
        if (ctc$veinOverlay.isOpen() && ctc$veinOverlay.charTyped(codePoint, modifiers)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "mouseScrolled", at = @At("HEAD"), cancellable = true)
    private void ctc$onMouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY, CallbackInfoReturnable<Boolean> cir) {
        if (ctc$veinOverlay.isMouseOver(mouseX, mouseY)) {
            cir.setReturnValue(true);
        }
    }

    @Unique
    private ResourceLocation ctc$resolveCurrentMapDimension() {
        if (this.mapProcessor != null) {
            MapWorld mapWorld = this.mapProcessor.getMapWorld();
            if (mapWorld != null) {
                MapDimension dim = mapWorld.getCurrentDimension();
                if (dim != null && dim.getDimId() != null) {
                    return dim.getDimId().location();
                }
            }
        }
        return null;
    }
}
