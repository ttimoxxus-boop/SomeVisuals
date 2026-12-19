package com.somevisuals.client.mixin;

import com.somevisuals.client.module.ModuleManager;
import net.minecraft.client.render.GameRenderer;
import net.minecraft.client.render.Camera;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.option.SimpleOption;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.util.math.RotationAxis;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(GameRenderer.class)
abstract class ViewMixin {
    @Inject(method = "render", at = @At("HEAD"))
    private void somevisuals$updateCameraUtilities(CallbackInfo ci) {
        var client = MinecraftClient.getInstance();
        ModuleManager.FREE_LOOK.update(client);
        ModuleManager.ZOOM.update(client);
    }

    @Inject(method = "getFov", at = @At("RETURN"), cancellable = true)
    private void somevisuals$zoom(Camera camera, float delta, boolean changingFov, CallbackInfoReturnable<Float> ci) {
        if (changingFov && MinecraftClient.getInstance().world != null) {
            ci.setReturnValue(ModuleManager.ZOOM.fov(ci.getReturnValue()));
        }
    }

    @Inject(method = "render", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/render/GameRenderer;renderWorld(Lnet/minecraft/client/render/RenderTickCounter;)V", shift = At.Shift.AFTER))
    private void somevisuals$motionBlur(org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        com.somevisuals.client.render.MotionBlurEffect.draw(MinecraftClient.getInstance());
    }
    @WrapOperation(method = "renderHand", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/render/GameRenderer;bobView(Lnet/minecraft/client/util/math/MatrixStack;F)V"))
    private void somevisuals$handBob(GameRenderer renderer, MatrixStack matrices, float delta, Operation<Void> original) {
        float strength = ModuleManager.TWEAKS.isEnabled() ? ModuleManager.TWEAKS.handBob.get() / 100f : 1f;
        if (strength == 1) {
            original.call(renderer, matrices, delta);
        } else if (strength > 0 && MinecraftClient.getInstance().getCameraEntity() instanceof AbstractClientPlayerEntity player) {
            var state = player.getState();
            double phase = state.getReverseLerpedDistanceMoved(delta) * Math.PI;
            float amount = state.lerpMovement(delta) * strength;
            float sway = (float) Math.sin(phase) * amount;
            matrices.translate(sway * .5f, (float) -Math.abs(Math.cos(phase) * amount), 0);
            matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(sway * 3));
            matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees((float) Math.abs(Math.cos(phase - .2) * amount) * 5));
        }
    }
    @ModifyArg(method = "getBasicProjectionMatrix", at = @At(value = "INVOKE", target = "Lorg/joml/Matrix4f;perspective(FFFF)Lorg/joml/Matrix4f;", remap = false), index = 1)
    private float somevisuals$aspect(float original) {
        return ModuleManager.ASPECT.active() ? ModuleManager.ASPECT.ratio(original) : original;
    }

    @WrapOperation(method = "tiltViewWhenHurt", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/option/SimpleOption;getValue()Ljava/lang/Object;"))
    private Object somevisuals$hurt(SimpleOption<?> option, Operation<Object> original) {
        if (ModuleManager.NO_HURT_CAM.isEnabled()) {
            return (Double) original.call(option) * ModuleManager.NO_HURT_CAM.strength.get() / 100;
        }
        return ModuleManager.TWEAKS.active() && ModuleManager.TWEAKS.hurt.get() ? 0.0 : original.call(option);
    }
}
