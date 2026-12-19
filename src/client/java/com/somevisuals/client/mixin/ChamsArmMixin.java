package com.somevisuals.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.somevisuals.client.module.ModuleManager;
import com.somevisuals.client.render.ChamsLayers;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(PlayerEntityRenderer.class)
abstract class ChamsArmMixin {
    @WrapOperation(method = "renderArm", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;submitModelPart(Lnet/minecraft/client/model/ModelPart;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/RenderLayer;IILnet/minecraft/client/texture/Sprite;)V"))
    private void somevisuals$arm(OrderedRenderCommandQueue queue, ModelPart part, MatrixStack matrices, RenderLayer layer,
            int light, int overlay, Sprite sprite, Operation<Void> original, MatrixStack pose,
            OrderedRenderCommandQueue commands, int packedLight, Identifier skin) {
        original.call(queue, part, matrices, layer, light, overlay, sprite);
        var client = MinecraftClient.getInstance();
        var chams = ModuleManager.HAND_CHAMS;
        if (chams.active() && client.player != null && !client.player.isInvisible()) {
            if (!chams.style.is("Шейдер")) queue.getBatchingQueue(1).submitModelPart(part, matrices, ChamsLayers.layer(skin), light, overlay,
                    sprite, chams.tint(), null);
            if (chams.usesShader()) queue.getBatchingQueue(2).submitModelPart(part, matrices, ChamsLayers.shader(skin, chams), light, overlay,
                    sprite, chams.tint(), null);
        }
    }
}
