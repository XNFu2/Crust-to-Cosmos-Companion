package com.xnfu.crust_to_cosmos.mixin.client;

import blusunrize.lib.manual.gui.ManualScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Fixes Immersive Engineering's {@link ManualScreen}:
 * <ul>
 *   <li>Divides mouse coordinates by {@code scaleFactor} in {@code mouseScrolled} and {@code mouseReleased}
 *       so directory scrolling works whenever {@code guiScale} differs from IE's {@code manualGuiScale}.</li>
 *   <li>Forwards unhandled {@code mouseDragged} events to {@code super.mouseDragged} with scaled
 *       coordinates so dragging the directory scrollbar thumb works smoothly.</li>
 * </ul>
 */
@Mixin(value = ManualScreen.class, remap = false)
public abstract class IeManualScreenMixin extends Screen {

    @Shadow
    private float scaleFactor;

    protected IeManualScreenMixin(Component title) {
        super(title);
    }

    @ModifyVariable(method = "mouseScrolled", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private double ctc$scaleScrollMouseX(double mouseX) {
        return (this.scaleFactor > 0.0F && this.scaleFactor != 1.0F) ? mouseX / this.scaleFactor : mouseX;
    }

    @ModifyVariable(method = "mouseScrolled", at = @At("HEAD"), argsOnly = true, ordinal = 1)
    private double ctc$scaleScrollMouseY(double mouseY) {
        return (this.scaleFactor > 0.0F && this.scaleFactor != 1.0F) ? mouseY / this.scaleFactor : mouseY;
    }

    @ModifyVariable(method = "mouseReleased", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private double ctc$scaleReleaseMouseX(double mouseX) {
        return (this.scaleFactor > 0.0F && this.scaleFactor != 1.0F) ? mouseX / this.scaleFactor : mouseX;
    }

    @ModifyVariable(method = "mouseReleased", at = @At("HEAD"), argsOnly = true, ordinal = 1)
    private double ctc$scaleReleaseMouseY(double mouseY) {
        return (this.scaleFactor > 0.0F && this.scaleFactor != 1.0F) ? mouseY / this.scaleFactor : mouseY;
    }

    @Inject(method = "mouseDragged", at = @At("RETURN"), cancellable = true)
    private void ctc$forwardMouseDraggedToWidgets(
            double mouseX,
            double mouseY,
            int button,
            double dragX,
            double dragY,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (!cir.getReturnValueZ()) {
            // Note: ManualScreen#mouseDragged already overwrote local params mouseX/mouseY with /scaleFactor at HEAD,
            // while dragX/dragY are still unscaled.
            double s = (this.scaleFactor > 0.0F && this.scaleFactor != 1.0F) ? this.scaleFactor : 1.0D;
            if (super.mouseDragged(mouseX, mouseY, button, dragX / s, dragY / s)) {
                cir.setReturnValue(true);
            }
        }
    }
}
