package com.somevisuals.client.mixin;

import com.somevisuals.client.module.ModuleManager;
import net.minecraft.client.render.SkyRendering;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SkyRendering.class)
abstract class SunMixin {
    @Inject(method = "renderSun", at = @At("HEAD"), cancellable = true)
    private void somevisuals$hideSun(float alpha, MatrixStack matrices, CallbackInfo ci) {
        if (ModuleManager.CUSTOM_WORLD.active() && ModuleManager.CUSTOM_WORLD.removeSun.get()) ci.cancel();
    }
}
