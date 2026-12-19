package com.somevisuals.client.mixin;

import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.render.entity.state.LivingEntityRenderState;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(LivingEntityRenderer.class)
public interface LivingModelAccess {
    @Invoker("setupTransforms") void somevisuals$transform(LivingEntityRenderState state, MatrixStack matrices, float yaw, float scale);
    @Invoker("scale") void somevisuals$scale(LivingEntityRenderState state, MatrixStack matrices);
}
