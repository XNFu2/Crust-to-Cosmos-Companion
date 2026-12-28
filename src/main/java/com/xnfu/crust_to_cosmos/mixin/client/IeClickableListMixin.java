package com.xnfu.crust_to_cosmos.mixin.client;

import blusunrize.lib.manual.gui.ClickableList;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Adds click-and-drag support to Immersive Engineering's Engineer's Manual directory scrollbar
 * ({@link ClickableList} previously rendered a scrollbar strip with zero pointer interaction).
 */
@Mixin(value = ClickableList.class, remap = false)
public abstract class IeClickableListMixin extends Button {

    @Shadow
    private int offset;

    @Shadow
    private int maxOffset;

    @Unique
    private boolean ctc$draggingScrollbar;

    protected IeClickableListMixin(int x, int y, int width, int height, Component message, OnPress onPress, CreateNarration createNarration) {
        super(x, y, width, height, message, onPress, createNarration);
    }

    @Unique
    private boolean ctc$isOverScrollbar(double mouseX, double mouseY) {
        if (!this.visible || !this.active || this.maxOffset <= 0) {
            return false;
        }
        int barLeft = this.getX() + this.width;
        int barRight = barLeft + 8;
        int barTop = this.getY();
        int barBottom = barTop + this.height;
        return mouseX >= barLeft && mouseX <= barRight && mouseY >= barTop && mouseY <= barBottom;
    }

    @Unique
    private void ctc$setOffsetFromMouseY(double mouseY) {
        if (this.maxOffset <= 0 || this.height <= 0) {
            return;
        }
        double rel = (mouseY - this.getY()) / (double) this.height;
        double clamped = Math.max(0.0D, Math.min(1.0D, rel));
        this.offset = (int) Math.round(clamped * this.maxOffset);
    }

    @Inject(method = "clicked", at = @At("HEAD"), cancellable = true)
    private void ctc$allowScrollbarClick(double mouseX, double mouseY, CallbackInfoReturnable<Boolean> cir) {
        if (this.ctc$isOverScrollbar(mouseX, mouseY)) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "onClick", at = @At("HEAD"), cancellable = true)
    private void ctc$beginScrollbarDrag(double mouseX, double mouseY, CallbackInfo ci) {
        if (this.ctc$isOverScrollbar(mouseX, mouseY)) {
            this.ctc$draggingScrollbar = true;
            this.ctc$setOffsetFromMouseY(mouseY);
            ci.cancel();
        }
    }

    @Override
    protected void onDrag(double mouseX, double mouseY, double dragX, double dragY) {
        if (this.ctc$draggingScrollbar) {
            this.ctc$setOffsetFromMouseY(mouseY);
            return;
        }
        super.onDrag(mouseX, mouseY, dragX, dragY);
    }

    @Override
    public void onRelease(double mouseX, double mouseY) {
        this.ctc$draggingScrollbar = false;
        super.onRelease(mouseX, mouseY);
    }

    @Override
    public boolean isMouseOver(double mouseX, double mouseY) {
        return super.isMouseOver(mouseX, mouseY) || this.ctc$isOverScrollbar(mouseX, mouseY);
    }
}
