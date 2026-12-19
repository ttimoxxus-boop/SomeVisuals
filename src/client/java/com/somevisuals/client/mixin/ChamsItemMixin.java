package com.somevisuals.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.somevisuals.client.module.ModuleManager;
import com.somevisuals.client.render.ChamsLayers;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.item.ItemRenderState;
import net.minecraft.client.render.model.BakedQuad;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.item.ItemDisplayContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

@Mixin(targets = "net.minecraft.client.render.item.ItemRenderState$LayerRenderState")
abstract class ChamsItemMixin {
    @WrapOperation(method = "render", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;submitItem(Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/item/ItemDisplayContext;III[ILjava/util/List;Lnet/minecraft/client/render/RenderLayer;Lnet/minecraft/client/render/item/ItemRenderState$Glint;)V"))
    private void somevisuals$item(OrderedRenderCommandQueue queue, MatrixStack matrices, ItemDisplayContext display,
            int light, int overlay, int outline, int[] tints, List<BakedQuad> quads, RenderLayer layer,
            ItemRenderState.Glint glint, Operation<Void> original) {
        var chams = ModuleManager.HAND_CHAMS;
        if (!chams.active() || !chams.heldItems.get() || quads.isEmpty() || !display.isFirstPerson()) {
            original.call(queue, matrices, display, light, overlay, outline, tints, quads, layer, glint);
            return;
        }
        List<BakedQuad> tinted = quads.stream().map(quad -> quad.tintIndex() == 0 ? quad : new BakedQuad(
                quad.position0(), quad.position1(), quad.position2(), quad.position3(), quad.packedUV0(), quad.packedUV1(),
                quad.packedUV2(), quad.packedUV3(), 0, quad.face(), quad.sprite(), quad.shade(), quad.lightEmission())).toList();
        var atlas = quads.getFirst().sprite().getAtlasId();
        original.call(queue, matrices, display, light, overlay, outline, new int[]{chams.tint()}, tinted,
                ChamsLayers.heldItem(atlas, chams), glint);
    }
}
