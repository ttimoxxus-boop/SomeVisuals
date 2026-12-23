package com.somevisuals.client.mixin;

import com.somevisuals.client.module.ModuleManager;
import com.somevisuals.client.util.Colors;
import com.somevisuals.client.render.AtmosphereSky;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.client.render.SkyRendering;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(SkyRendering.class)
abstract class SkyTintMixin {
    @Inject(method = "renderTopSky", at = @At("RETURN"))
    private void somevisuals$nebula(int color, CallbackInfo ci) { AtmosphereSky.draw(); }

    @Inject(method = "renderGlowingSky", at = @At("HEAD"), cancellable = true)
    private void somevisuals$hideVanillaHorizonGlow(net.minecraft.client.util.math.MatrixStack matrices,
                                                    float angle, int color, CallbackInfo ci) {
        var atmosphere = ModuleManager.ATMOSPHERE;
        if (atmosphere.active() && atmosphere.customSky.get()) ci.cancel();
    }

    @ModifyVariable(method = "renderSun", at = @At("HEAD"), argsOnly = true)
    private float somevisuals$sun(float opacity) {
        return ModuleManager.ATMOSPHERE.sun.get() ? opacity * (1 - AtmosphereSky.opacity()) : opacity;
    }

    @ModifyVariable(method = "renderMoon", at = @At("HEAD"), argsOnly = true)
    private float somevisuals$moon(float opacity) { return opacity * (1 - AtmosphereSky.opacity()); }

    @ModifyVariable(method = "renderTopSky", at = @At("HEAD"), argsOnly = true)
    private int somevisuals$sky(int base) {
        var world = ModuleManager.CUSTOM_WORLD;
        if (!world.active()) return base;
        int tint = world.sky.get();
        if (world.skyStyle.is("Шейдерное")) {
            float wave = (float) (.5 + .5 * Math.sin(System.nanoTime() / 3_000_000_000.0));
            tint = Colors.lerp(tint, 0x6C8CFFFF, .18f + wave * .12f);
        }
        return (base & 0xFF000000) | (Colors.lerp(base, tint, (tint >>> 24) / 255f) & 0xFFFFFF);
    }
}
