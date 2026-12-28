package com.xnfu.crust_to_cosmos.client.advanced;

import com.xnfu.crust_to_cosmos.feature.advanced.AdvancedMachine;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.HitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.model.geometry.IGeometryLoader;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

public final class AdvancedClientInit {
    private AdvancedClientInit() {}

    public static void init(IEventBus bus) {
        bus.addListener(AdvancedClientInit::screens);
        bus.addListener(AdvancedClientInit::renderers);
        bus.addListener(AdvancedClientInit::models);
        NeoForge.EVENT_BUS.addListener(AdvancedClientInit::tooltip);
        NeoForge.EVENT_BUS.addListener(AdvancedClientInit::openGuide);
        AdvancedMachine.setPreviewHandler(AdvancedPreview::toggle);
        AdvancedPreview.init(bus);
    }

    private static void screens(RegisterMenuScreensEvent event) {
        for (var machine : AdvancedMachine.values()) event.register(machine.menu(), AdvancedScreen::new);
    }

    private static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        for (var machine : AdvancedMachine.values())
            event.registerBlockEntityRenderer(machine.blockEntityType(), ctx -> new AdvancedRenderer());
    }

    private static void models(ModelEvent.RegisterGeometryLoaders event) {
        IGeometryLoader<AdvancedModel.Geometry> part = (json, ctx) -> new AdvancedModel.Geometry(json, false);
        IGeometryLoader<AdvancedModel.Geometry> item = (json, ctx) -> new AdvancedModel.Geometry(json, true);
        event.register(ResourceLocation.fromNamespaceAndPath("crust_to_cosmos", "advanced_part"), part);
        event.register(ResourceLocation.fromNamespaceAndPath("crust_to_cosmos", "advanced_item"), item);
    }

    static Component label(String key, Object... args) {
        return Component.translatable("gui.crust_to_cosmos.advanced." + key, args);
    }

    private static void tooltip(ItemTooltipEvent event) {
        for (var machine : AdvancedMachine.values()) {
            var stack = event.getItemStack();
            if (!stack.is(machine.controller()) && !stack.is(machine.item())) continue;
            var layout = machine.layout;
            event.getToolTip().add(label("size", layout.sizeX(), layout.sizeZ(), layout.sizeY())
                    .copy().withStyle(ChatFormatting.GRAY));
            if (stack.is(machine.item())) {
                event.getToolTip().add(label("preview").copy().withStyle(ChatFormatting.GOLD));
            } else {
                event.getToolTip().add(label("hologram").copy().withStyle(ChatFormatting.AQUA));
                event.getToolTip().add(label("build").copy().withStyle(ChatFormatting.GOLD));
            }
            event.getToolTip().add(label("guide").copy().withStyle(ChatFormatting.AQUA));
        }
    }

    // Only consume a use in open air. Block placement and controller interactions stay server-owned.
    private static void openGuide(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isUseItem()) return;
        var mc = Minecraft.getInstance();
        if (mc.player == null || !mc.player.isShiftKeyDown() || mc.hitResult == null ||
                mc.hitResult.getType() != HitResult.Type.MISS) return;
        var stack = mc.player.getItemInHand(event.getHand());
        for (var machine : AdvancedMachine.values()) {
            if (stack.is(machine.controller()) || stack.is(machine.item())) {
                event.setSwingHand(false);
                event.setCanceled(true);
                mc.setScreen(new AssemblyGuide(machine));
                return;
            }
        }
    }
}
