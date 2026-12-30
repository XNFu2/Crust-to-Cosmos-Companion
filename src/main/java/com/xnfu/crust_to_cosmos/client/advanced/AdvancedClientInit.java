package com.xnfu.crust_to_cosmos.client.advanced;

import com.xnfu.crust_to_cosmos.feature.advanced.AdvancedMachine;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.HitResult;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.model.geometry.IGeometryLoader;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

public final class AdvancedClientInit {
    private AdvancedClientInit() {}

    public static void init(IEventBus bus) {
        bus.addListener(AdvancedClientInit::screens);
        bus.addListener(AdvancedClientInit::models);
        bus.addListener(AdvancedClientInit::lights);
        if (net.neoforged.fml.ModList.get().isLoaded("fusion")) FusionPanels.init(bus);
        NeoForge.EVENT_BUS.addListener(AdvancedClientInit::tooltip);
        NeoForge.EVENT_BUS.addListener(AdvancedClientInit::openGuide);
        AdvancedMachine.setPreviewHandler(AdvancedPreview::toggle);
        AdvancedPreview.init(bus);
    }

    private static void lights(EntityRenderersEvent.RegisterRenderers event) {
        for (var machine : AdvancedMachine.values())
            event.registerBlockEntityRenderer(machine.blockEntityType(), ctx -> new ChamberLightRenderer());
    }

    private static void screens(RegisterMenuScreensEvent event) {
        for (var machine : AdvancedMachine.values()) event.register(machine.menu(), AdvancedScreen::new);
    }

    private static void models(ModelEvent.RegisterGeometryLoaders event) {
        IGeometryLoader<AdvancedModel.Geometry> part =
                (json, ctx) -> new AdvancedModel.Geometry(json.get("controller").getAsString());
        event.register(ResourceLocation.fromNamespaceAndPath("crust_to_cosmos", "advanced_part"), part);
    }

    static Component label(String key, Object... args) {
        return Component.translatable("gui.crust_to_cosmos.advanced." + key, args);
    }

    private static void tooltip(ItemTooltipEvent event) {
        var stack = event.getItemStack();
        var id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (!id.getNamespace().equals("crust_to_cosmos")) return;
        String detail = switch (id.getPath()) {
            case "item_inlet", "item_outlet", "fluid_inlet", "energy_inlet" -> "bay_port";
            case "parallel_module" -> "bay_parallel";
            case "speed_module" -> "bay_speed";
            case "efficiency_module" -> "bay_efficiency";
            case "advanced_casing" -> "bay_reset";
            default -> null;
        };
        if (detail != null) {
            var lines = event.getToolTip();
            lines.add(label(detail).copy().withStyle(ChatFormatting.AQUA));
            if (id.getPath().endsWith("_module"))
                lines.add(label("bay_module").copy().withStyle(ChatFormatting.GRAY));
            lines.add(label("bay_swap").copy().withStyle(ChatFormatting.GOLD));
            return;
        }
        for (var machine : AdvancedMachine.values()) {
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
