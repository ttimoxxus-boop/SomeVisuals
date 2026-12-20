package com.somevisuals.client.mixin;

import com.somevisuals.client.module.ModuleManager;
import com.somevisuals.client.render.PlayerKillEffects;
import net.minecraft.entity.LivingEntity;
import net.minecraft.client.world.ClientWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
abstract class DeathParticlesMixin {
    @Inject(method = "updatePostDeath", at = @At("HEAD"))
    private void somevisuals$captureDeath(CallbackInfo ci) {
        var entity = (LivingEntity) (Object) this;
        if (entity.deathTime == 0 && entity.getEntityWorld() instanceof ClientWorld) {
            PlayerKillEffects.spawn(entity);
            ModuleManager.KILL_SOUND.onDeath(entity);
        }
    }

    @Inject(method = "addDeathParticles", at = @At("HEAD"), cancellable = true)
    private void somevisuals$replaceDeathParticles(CallbackInfo ci) {
        var entity = (LivingEntity) (Object) this;
        if (PlayerKillEffects.hides(entity.getId())) ci.cancel();
    }
}
