package com.somevisuals.client.mixin;

import com.somevisuals.client.module.ModuleManager;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.effect.StatusEffects;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(WorldRenderer.class)
abstract class DarknessSkyMixin {
    @Inject(method = "hasBlindnessOrDarkness", at = @At("HEAD"), cancellable = true)
    private void somevisuals$showSky(Camera camera, CallbackInfoReturnable<Boolean> ci) {
        var tweaks = ModuleManager.TWEAKS;
        if (tweaks.active() && tweaks.darkness.get() && camera.getFocusedEntity() instanceof LivingEntity entity) {
            ci.setReturnValue(entity.hasStatusEffect(StatusEffects.BLINDNESS));
        }
    }
}
