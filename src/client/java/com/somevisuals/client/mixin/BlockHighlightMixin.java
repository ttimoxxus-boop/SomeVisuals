package com.somevisuals.client.mixin;

import com.somevisuals.client.module.ModuleManager;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.render.state.OutlineRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.util.math.MatrixStack;

@Mixin(WorldRenderer.class)
abstract class BlockHighlightMixin {
    @Inject(method = "drawBlockOutline", at = @At("HEAD"), cancellable = true)
    private void somevisuals$replaceOutline(MatrixStack matrices, VertexConsumer vertices, double x, double y,
            double z, OutlineRenderState outline, int color, float width, CallbackInfo ci) {
        if (ModuleManager.BLOCK_HIGHLIGHT.active()) ci.cancel();
    }
}
