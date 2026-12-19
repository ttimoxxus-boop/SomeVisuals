package com.somevisuals.client.mixin;

import com.somevisuals.client.hud.HudManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(ClientPlayerInteractionManager.class)
abstract class CooldownItemMixin {
    @WrapMethod(method = "interactItem")
    private ActionResult somevisuals$rememberItem(PlayerEntity player, Hand hand, Operation<ActionResult> original) {
        boolean track = player == MinecraftClient.getInstance().player && HudManager.COOLDOWNS.isVisible();
        ItemStack used = track ? player.getStackInHand(hand).copy() : ItemStack.EMPTY;
        ActionResult result = original.call(player, hand);
        if (!used.isEmpty() && (result.isAccepted() || used.isOf(net.minecraft.item.Items.WIND_CHARGE)))
            HudManager.COOLDOWNS.remember(player, used);
        return result;
    }
}
