package com.somevisuals.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.somevisuals.client.module.ModuleManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.util.PlayerInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ClientPlayerEntity.class)
abstract class AutoSprintMixin {
    @WrapOperation(method = "tickMovement", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/PlayerInput;sprint()Z"))
    private boolean somevisuals$sprintKey(PlayerInput input, Operation<Boolean> original) {
        var client = MinecraftClient.getInstance();
        var player = (ClientPlayerEntity) (Object) this;
        return original.call(input) || (ModuleManager.AUTO_SPRINT.isEnabled() && player == client.player
                && client.currentScreen == null && input.forward() && !input.sneak() && !player.isSneaking()
                && !player.horizontalCollision && !player.isUsingItem() && !player.hasVehicle()
                && !player.hasStatusEffect(net.minecraft.entity.effect.StatusEffects.BLINDNESS)
                && (player.getHungerManager().getFoodLevel() > 6 || player.getAbilities().allowFlying));
    }
}
