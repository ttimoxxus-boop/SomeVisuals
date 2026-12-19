package com.somevisuals.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.somevisuals.client.module.ModuleManager;
import com.somevisuals.client.render.ChamsLayers;
import com.somevisuals.client.render.PlayerKillEffects;
import com.somevisuals.client.render.DeathModelState;
import net.minecraft.entity.LivingEntity;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.model.Model;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.command.ModelCommandRenderer;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.render.entity.state.LivingEntityRenderState;
import net.minecraft.client.render.state.CameraRenderState;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntityRenderer.class)
abstract class ChamsSkinMixin {
    @Inject(method = "updateRenderState(Lnet/minecraft/entity/LivingEntity;Lnet/minecraft/client/render/entity/state/LivingEntityRenderState;F)V",
            at = @At("RETURN"))
    private void somevisuals$extractDeathModel(LivingEntity entity, LivingEntityRenderState state, float delta, CallbackInfo ci) {
        ((DeathModelState) state).somevisuals$setDeathModelHidden(entity.deathTime > 0 && PlayerKillEffects.hides(entity.getId()));
    }

    @Inject(method = "render(Lnet/minecraft/client/render/entity/state/LivingEntityRenderState;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;Lnet/minecraft/client/render/state/CameraRenderState;)V",
            at = @At("HEAD"), cancellable = true)
    private void somevisuals$hideDeathModel(LivingEntityRenderState state, MatrixStack matrices,
                                          OrderedRenderCommandQueue queue, CameraRenderState camera, CallbackInfo ci) {
        if (((DeathModelState) state).somevisuals$isDeathModelHidden()) ci.cancel();
    }

    @WrapOperation(method = "render(Lnet/minecraft/client/render/entity/state/LivingEntityRenderState;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;Lnet/minecraft/client/render/state/CameraRenderState;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;submitModel(Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/RenderLayer;IIILnet/minecraft/client/texture/Sprite;ILnet/minecraft/client/render/command/ModelCommandRenderer$CrumblingOverlayCommand;)V"))
    private <S> void somevisuals$skin(OrderedRenderCommandQueue queue, Model<? super S> model, S state,
            MatrixStack matrices, RenderLayer layer, int light, int overlay, int color, Sprite sprite,
            int outline, ModelCommandRenderer.CrumblingOverlayCommand crumbling, Operation<Void> original) {
        original.call(queue, model, state, matrices, layer, light, overlay, color, sprite, outline, crumbling);
        if (state instanceof PlayerEntityRenderState player && somevisuals$ownSkin(player)) {
            var skin = player.skinTextures.body().texturePath();
            var chams = ModuleManager.SKIN_CHAMS;
            if (!chams.style.is("Шейдер")) {
                queue.getBatchingQueue(1).submitModel(model, state, matrices, ChamsLayers.layer(skin), light,
                        overlay, ModuleManager.SKIN_CHAMS.tint(), sprite, 0, null);
            }
            if (chams.usesShader()) queue.getBatchingQueue(2).submitModel(model, state, matrices, ChamsLayers.shader(skin, chams), light,
                    overlay, chams.tint(), sprite, 0, null);
        }
    }

    private static boolean somevisuals$ownSkin(PlayerEntityRenderState state) {
        var client = MinecraftClient.getInstance();
        return ModuleManager.SKIN_CHAMS.active() && !client.options.getPerspective().isFirstPerson()
                && client.player != null && state.id == client.player.getId()
                && !state.invisible && !state.invisibleToPlayer;
    }
}
