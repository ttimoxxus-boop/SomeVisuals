package com.somevisuals.client.render;

import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.Vec3d;

abstract class KillEffectInstance {
    final FrozenLivingSnapshot player;
    final int tint;
    final double size;
    final long seed;
    final double lifetime;
    double age;

    KillEffectInstance(FrozenLivingSnapshot player, int tint, double size, long seed, double lifetime) {
        this.player = player;
        this.tint = tint;
        this.size = size;
        this.seed = seed;
        this.lifetime = lifetime;
    }

    final void update(double dt) { age = Math.min(lifetime, age + dt); }
    final boolean isFinished() { return age >= lifetime; }
    abstract void render(MatrixStack matrices, VertexConsumerProvider.Immediate consumers, Vec3d camPos);
}
