package com.xnfu.crust_to_cosmos.feature.flint;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockEvent;

/** A broken (zero durability) flint tool cannot attack, mine or break blocks until repaired. */
final class FlintToolEvents {
    private FlintToolEvents() {}

    static void register(IEventBus gameBus) {
        gameBus.addListener(FlintToolEvents::onAttack);
        gameBus.addListener(FlintToolEvents::onLeftClickBlock);
        gameBus.addListener(FlintToolEvents::onBreak);
    }

    private static void onAttack(AttackEntityEvent event) {
        if (FlintDurability.isBroken(event.getEntity().getMainHandItem())) {
            event.setCanceled(true);
        }
    }

    private static void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (FlintDurability.isBroken(event.getItemStack())) {
            event.setCanceled(true);
        }
    }

    private static void onBreak(BlockEvent.BreakEvent event) {
        if (FlintDurability.isBroken(event.getPlayer().getMainHandItem())) {
            event.setCanceled(true);
        }
    }
}
