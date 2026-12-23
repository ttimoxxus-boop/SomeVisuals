package com.somevisuals.client.mixin;

import com.somevisuals.client.module.ModuleManager;
import net.minecraft.client.render.LightmapTextureManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LightmapTextureManager.class)
abstract class LightTintMixin {
    @org.spongepowered.asm.mixin.Shadow private boolean dirty;
    @org.spongepowered.asm.mixin.Unique private float somevisuals$previous;
    @org.spongepowered.asm.mixin.Unique private float somevisuals$gamma = -1;
    @org.spongepowered.asm.mixin.Unique private boolean somevisuals$noDarkness;
    @org.spongepowered.asm.mixin.Unique private int somevisuals$worldTint;

    @org.spongepowered.asm.mixin.injection.Inject(method = "update", at = @At("HEAD"))
    private void somevisuals$refresh(float delta, org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        float value = ModuleManager.BRIGHT.active() ? ModuleManager.BRIGHT.amount.get() / 100 : 0;
        var world = ModuleManager.CUSTOM_WORLD;
        float gamma = world.active() && world.overrideLight.get() ? world.light.get() : -1;
        boolean noDarkness = ModuleManager.TWEAKS.active() && ModuleManager.TWEAKS.darkness.get();
        var atmosphere = ModuleManager.ATMOSPHERE;
        int tint = atmosphere.active() && atmosphere.tintLighting.get() ? atmosphere.worldTint.get() : 0;
        if (value != somevisuals$previous || gamma != somevisuals$gamma || noDarkness != somevisuals$noDarkness || tint != somevisuals$worldTint) dirty = true;
        somevisuals$worldTint = tint;
        somevisuals$noDarkness = noDarkness;
        somevisuals$previous = value;
        somevisuals$gamma = gamma;
    }

    // Fourth float in 1.21.11's LightmapInfo is the night vision blend.
    @org.spongepowered.asm.mixin.injection.ModifyArg(method = "update", at = @At(value = "INVOKE", target =
            "Lcom/mojang/blaze3d/buffers/Std140Builder;putFloat(F)Lcom/mojang/blaze3d/buffers/Std140Builder;", ordinal = 3), index = 0)
    private float somevisuals$bright(float value) { return Math.max(value, somevisuals$previous); }

    @org.spongepowered.asm.mixin.injection.ModifyArg(method = "update", at = @At(value = "INVOKE", target =
            "Lcom/mojang/blaze3d/buffers/Std140Builder;putFloat(F)Lcom/mojang/blaze3d/buffers/Std140Builder;", ordinal = 4), index = 0)
    private float somevisuals$darkness(float value) { return somevisuals$noDarkness ? 0f : value * (1f - somevisuals$previous); }

    @org.spongepowered.asm.mixin.injection.ModifyArg(method = "update", at = @At(value = "INVOKE", target =
            "Lcom/mojang/blaze3d/buffers/Std140Builder;putVec3(Lorg/joml/Vector3fc;)Lcom/mojang/blaze3d/buffers/Std140Builder;", ordinal = 0), index = 0)
    private org.joml.Vector3fc somevisuals$skyLight(org.joml.Vector3fc original) {
        int tint = somevisuals$worldTint;
        float amount = (tint >>> 24) / 255f;
        if (amount == 0) return original;
        return new org.joml.Vector3f(original).lerp(new org.joml.Vector3f((tint >> 16 & 255) / 255f,
                (tint >> 8 & 255) / 255f, (tint & 255) / 255f), amount);
    }

    @com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(method = "update",
            slice = @org.spongepowered.asm.mixin.injection.Slice(from = @At(value = "INVOKE", target =
                    "Lnet/minecraft/client/option/GameOptions;getGamma()Lnet/minecraft/client/option/SimpleOption;")),
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/option/SimpleOption;getValue()Ljava/lang/Object;", ordinal = 0))
    private Object somevisuals$gamma(net.minecraft.client.option.SimpleOption<?> option,
            com.llamalad7.mixinextras.injector.wrapoperation.Operation<Object> original) {
        return somevisuals$gamma >= 0 ? (double) somevisuals$gamma : original.call(option);
    }
}
