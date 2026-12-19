package com.somevisuals.client.mixin;

import com.somevisuals.client.render.VisualCulling;
import net.minecraft.client.render.Camera;
import net.minecraft.client.render.Frustum;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.client.render.WorldRenderer;
import net.minecraft.client.render.state.WorldRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(WorldRenderer.class)
abstract class VisualCullingMixin {
    @Inject(method = "fillEntityRenderStates", at = @At("HEAD"))
    private void somevisuals$captureFrustum(Camera camera, Frustum frustum, RenderTickCounter ticks,
                                           WorldRenderState state, CallbackInfo ci) {
        VisualCulling.setFrustum(frustum);
    }
}
