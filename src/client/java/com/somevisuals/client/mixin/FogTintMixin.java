package com.somevisuals.client.mixin;

import com.somevisuals.client.module.ModuleManager;
import com.somevisuals.client.render.AtmosphereSky;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.effect.StatusEffects;
import java.nio.ByteBuffer;
import net.minecraft.block.enums.CameraSubmersionType;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.fog.FogRenderer;
import net.minecraft.client.render.fog.FogModifier;
import net.minecraft.client.render.fog.DarknessEffectFogModifier;
import net.minecraft.client.render.fog.WaterFogModifier;
import net.minecraft.client.render.fog.LavaFogModifier;
import net.minecraft.client.render.fog.AtmosphericFogModifier;
import net.minecraft.entity.Entity;
import net.minecraft.client.world.ClientWorld;
import org.joml.Vector4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(FogRenderer.class)
abstract class FogTintMixin {
    @WrapOperation(method = {"getFogColor", "applyFog(Lnet/minecraft/client/render/Camera;ILnet/minecraft/client/render/RenderTickCounter;FLnet/minecraft/client/world/ClientWorld;)Lorg/joml/Vector4f;"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/fog/FogModifier;shouldApply(Lnet/minecraft/block/enums/CameraSubmersionType;Lnet/minecraft/entity/Entity;)Z"))
    private boolean somevisuals$selectFog(FogModifier modifier, CameraSubmersionType medium, Entity entity, Operation<Boolean> original) {
        var tweaks = ModuleManager.TWEAKS;
        if (tweaks.active()) {
            if (tweaks.darkness.get() && modifier instanceof DarknessEffectFogModifier) return false;
            boolean clearFluid = (medium == CameraSubmersionType.WATER && tweaks.waterFog.get())
                    || (medium == CameraSubmersionType.LAVA && tweaks.lavaFog.get());
            if (clearFluid) {
                if (modifier instanceof WaterFogModifier || modifier instanceof LavaFogModifier) return false;
                if (modifier instanceof AtmosphericFogModifier) medium = CameraSubmersionType.ATMOSPHERIC;
            }
        }
        return original.call(modifier, medium, entity);
    }

    @WrapOperation(method = "applyFog(Lnet/minecraft/client/render/Camera;ILnet/minecraft/client/render/RenderTickCounter;FLnet/minecraft/client/world/ClientWorld;)Lorg/joml/Vector4f;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/fog/FogRenderer;applyFog(Ljava/nio/ByteBuffer;ILorg/joml/Vector4f;FFFFFF)V"))
    private void somevisuals$clearFog(FogRenderer renderer, ByteBuffer buffer, int offset, Vector4f color,
            float start, float end, float distanceStart, float distanceEnd, float skyEnd, float cloudEnd,
            Operation<Void> original, Camera camera, int distance, RenderTickCounter ticks, float darkness, ClientWorld world) {
        var player = MinecraftClient.getInstance().player;
        float fade = AtmosphereSky.fog();
        var atmosphere = ModuleManager.ATMOSPHERE;
        boolean ordinaryFog = camera.getSubmersionType() == CameraSubmersionType.NONE && player != null
                && !player.hasStatusEffect(StatusEffects.BLINDNESS)
                && (!player.hasStatusEffect(StatusEffects.DARKNESS) || ModuleManager.TWEAKS.active() && ModuleManager.TWEAKS.darkness.get());
        float scale = ordinaryFog && atmosphere.active() && !atmosphere.fog.get() ? atmosphere.fogDistance.get() / 100f : 1f;
        float extra = ordinaryFog ? fade * distanceEnd * 4 : 0;
        original.call(renderer, buffer, offset, color, start * scale + extra, end * scale + extra,
                distanceStart + extra, distanceEnd + extra, skyEnd * scale + extra, cloudEnd * scale + extra);
    }

    @Inject(method = "getFogColor", at = @At("RETURN"))
    private void somevisuals$fog(Camera camera, float tick, ClientWorld world, int distance, float darkness,
            CallbackInfoReturnable<Vector4f> ci) {
        var settings = ModuleManager.CUSTOM_WORLD;
        if (camera.getSubmersionType() != CameraSubmersionType.NONE) return;
        Vector4f color = ci.getReturnValue();
        if (settings.active()) {
            if (settings.removeFog.get() && !ModuleManager.ATMOSPHERE.active()) color.set(0, 0, 0, 0);
            else if (!settings.removeFog.get()) tint(color, settings.fog.get());
        }
        if (ModuleManager.ATMOSPHERE.active()) {
            tint(color, ModuleManager.ATMOSPHERE.worldTint.get());
        }
    }

    @org.spongepowered.asm.mixin.Unique
    private static void tint(Vector4f color, int tint) {
        float amount = (tint >>> 24) / 255f;
        color.x += ((tint >>> 16 & 255) / 255f - color.x) * amount;
        color.y += ((tint >>> 8 & 255) / 255f - color.y) * amount;
        color.z += ((tint & 255) / 255f - color.z) * amount;
    }
}
