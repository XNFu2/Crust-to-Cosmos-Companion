package com.xnfu.crust_to_cosmos.mixin;

import com.xnfu.crust_to_cosmos.feature.flint.FlintDurability;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.function.Consumer;

/**
 * Vanilla ItemStack.hurtAndBreak shrinks the stack and fires onBreak once damage reaches max.
 * Flint tools instead clamp at max damage (zero durability left) and stay in the inventory.
 * The ServerPlayer and EquipmentSlot overloads delegate to this LivingEntity overload, so one
 * head injection covers every hurtAndBreak path while non-flint items keep vanilla behavior.
 */
@Mixin(ItemStack.class)
public abstract class ItemStackFlintDurabilityMixin {
    @Inject(
            method = "hurtAndBreak(ILnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/LivingEntity;Ljava/util/function/Consumer;)V",
            at = @At("HEAD"),
            cancellable = true,
            require = 1,
            allow = 1)
    private void ctc$keepBrokenFlint(
            int amount,
            ServerLevel level,
            LivingEntity entity,
            Consumer<Item> onBreak,
            CallbackInfo ci) {
        ItemStack self = (ItemStack) (Object) this;
        if (!FlintDurability.isFlintTool(self) || !self.isDamageableItem()) {
            return;
        }
        ci.cancel();

        // Same order as vanilla: Item.damageItem hook, infinite-material bypass, then Unbreaking.
        int loss = self.getItem().damageItem(self, amount, entity, onBreak);
        if (entity == null || !entity.hasInfiniteMaterials()) {
            if (loss > 0) {
                loss = EnchantmentHelper.processDurabilityChange(level, self, loss);
                if (loss <= 0) {
                    return;
                }
            }
            if (entity instanceof ServerPlayer player && loss != 0) {
                CriteriaTriggers.ITEM_DURABILITY_CHANGED.trigger(player, self, self.getDamageValue() + loss);
            }
            int next = FlintDurability.damageAfterLoss(self.getDamageValue(), self.getMaxDamage(), loss);
            self.setDamageValue(next);
            // Deliberately no shrink(1) and no onBreak.accept(...): the tool is retained at zero durability.
        }
    }
}
