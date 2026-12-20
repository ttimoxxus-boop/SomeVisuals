package com.somevisuals.client.mixin;

import com.somevisuals.client.module.ModuleManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityStatuses;
import net.minecraft.client.particle.ParticleManager;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.item.ItemStack;
import net.minecraft.particle.ParticleEffect;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.somevisuals.client.render.DeathAndTotemEffects;
import net.minecraft.network.packet.s2c.play.EntityStatusS2CPacket;
import net.minecraft.network.packet.s2c.play.ItemPickupAnimationS2CPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPlayNetworkHandler.class)
abstract class PickupMixin {
    @Inject(method = "onEntityStatus", at = @At("HEAD"))
    private void somevisuals$totemSound(EntityStatusS2CPacket packet, CallbackInfo ci) {
        if (packet.getStatus() != EntityStatuses.USE_TOTEM_OF_UNDYING) return;
        var client = MinecraftClient.getInstance();
        if (client.world == null || client.player == null) return;
        if (packet.getEntity(client.world) == client.player) ModuleManager.TOTEM_SOUND.play();
    }

    @WrapOperation(method = "onEntityStatus", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/particle/ParticleManager;addEmitter(Lnet/minecraft/entity/Entity;Lnet/minecraft/particle/ParticleEffect;I)V"))
    private void somevisuals$totemParticles(ParticleManager manager, Entity entity, ParticleEffect effect, int age, Operation<Void> original) {
        var client = MinecraftClient.getInstance();
        if (ModuleManager.TOTEM_EFFECT.isEnabled() && entity == client.player && client.world != null
                && entity instanceof LivingEntity living && !entity.isInvisible()) {
            DeathAndTotemEffects.spawnTotem(client.world, living);
        } else {
            original.call(manager, entity, effect, age);
        }
    }

    @WrapOperation(method = "onEntityStatus", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/render/GameRenderer;showFloatingItem(Lnet/minecraft/item/ItemStack;)V"))
    private void somevisuals$totemPopup(GameRenderer renderer, ItemStack stack, Operation<Void> original) {
        var player = MinecraftClient.getInstance().player;
        if (!ModuleManager.TOTEM_EFFECT.isEnabled() || !ModuleManager.TOTEM_EFFECT.compact.get()
                || player == null || player.isInvisible()) original.call(renderer, stack);
    }

    @Inject(method = "onItemPickupAnimation", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/world/ClientWorld;getEntityById(I)Lnet/minecraft/entity/Entity;", ordinal = 0))
    private void somevisuals$pickup(ItemPickupAnimationS2CPacket packet, CallbackInfo ci) {
        if (!ModuleManager.ITEM_PICKUP_LOGGER.isEnabled()) return;
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player == null || client.world == null || packet.getStackAmount() <= 0
                || client.player.getId() != packet.getCollectorEntityId()) return;
        if (client.world.getEntityById(packet.getEntityId()) instanceof ItemEntity item) {
            ModuleManager.ITEM_PICKUP_LOGGER.pickup(client, item.getStack(), packet.getStackAmount());
        }
    }
}
