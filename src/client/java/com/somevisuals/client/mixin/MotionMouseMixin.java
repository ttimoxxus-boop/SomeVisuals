package com.somevisuals.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.somevisuals.client.module.ModuleManager;
import com.somevisuals.client.render.MotionBlurEffect;
import net.minecraft.client.Mouse;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.util.math.MathHelper;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Mouse.class)
abstract class MotionMouseMixin {
    @Inject(method = "onMouseScroll", at = @At("HEAD"), cancellable = true)
    private void somevisuals$zoomScroll(long window, double horizontal, double vertical, CallbackInfo ci) {
        var client = MinecraftClient.getInstance();
        if (window == client.getWindow().getHandle() && ModuleManager.ZOOM.scroll(client, vertical)) ci.cancel();
    }

    @WrapOperation(method = "updateMouse", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/network/ClientPlayerEntity;changeLookDirection(DD)V"))
    private void somevisuals$mouseLook(ClientPlayerEntity player, double x, double y, Operation<Void> original) {
        float yaw = player.getYaw(), pitch = player.getPitch();
        if (ModuleManager.FREE_LOOK.move(MinecraftClient.getInstance(), x, y)) return;
        double scale = ModuleManager.ZOOM.mouseScale();
        original.call(player, x * scale, y * scale);
        if (ModuleManager.MOTION_BLUR.active()) {
            MotionBlurEffect.recordLook(player, MathHelper.wrapDegrees(player.getYaw() - yaw), player.getPitch() - pitch);
        }
    }
}
