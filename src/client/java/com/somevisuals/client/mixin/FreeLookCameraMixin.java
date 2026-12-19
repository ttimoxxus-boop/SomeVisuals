package com.somevisuals.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.somevisuals.client.module.ModuleManager;
import net.minecraft.client.render.Camera;
import net.minecraft.entity.Entity;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Camera.class)
abstract class FreeLookCameraMixin {
    @WrapOperation(method = "update", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/render/Camera;setRotation(FF)V", ordinal = 1))
    private void somevisuals$cameraRotation(Camera camera, float yaw, float pitch, Operation<Void> original,
            World world, Entity focused) {
        var freeLook = ModuleManager.FREE_LOOK;
        if (freeLook.controls(focused)) original.call(camera, freeLook.yaw(), freeLook.pitch());
        else original.call(camera, yaw, pitch);
    }
}
