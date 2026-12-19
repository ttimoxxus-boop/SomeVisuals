package com.somevisuals.client.render;

import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.math.Vec3d;

abstract class FrozenLivingSnapshot {
    final Vec3d position;
    final float width, height;

    FrozenLivingSnapshot(LivingEntity entity) {
        position = entity.getEntityPos();
        width = entity.getWidth();
        height = entity.getHeight();
    }

    abstract void render(MatrixStack matrices, VertexConsumerProvider.Immediate consumers, Vec3d relative,
                         float sway, int color, int iceColor, float freeze);
}
