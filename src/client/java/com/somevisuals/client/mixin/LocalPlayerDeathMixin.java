package com.somevisuals.client.mixin;

import com.somevisuals.client.render.PlayerKillEffects;
import net.minecraft.client.network.ClientPlayerEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPlayerEntity.class)
abstract class LocalPlayerDeathMixin {
    @Inject(method = "updatePostDeath", at = @At("HEAD"))
    private void somevisuals$captureLocalDeath(CallbackInfo ci) {
        var player = (ClientPlayerEntity) (Object) this;
        if (player.deathTime == 0) PlayerKillEffects.spawn(player);
    }
}
