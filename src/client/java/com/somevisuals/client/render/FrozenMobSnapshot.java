package com.somevisuals.client.render;

import com.somevisuals.client.mixin.AnimalModelAccess;
import com.somevisuals.client.mixin.LivingModelAccess;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.render.entity.model.EntityModel;
import net.minecraft.client.render.entity.state.LivingEntityRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

final class FrozenMobSnapshot extends FrozenLivingSnapshot {
    private final LivingEntityRenderState pose;
    private final EntityModel<? super LivingEntityRenderState> model;
    private final LivingModelAccess transforms;
    private final Identifier texture;

    @SuppressWarnings("unchecked")
    FrozenMobSnapshot(LivingEntity mob, LivingEntityRenderer<?, ?, ?> source) {
        super(mob);
        var renderer = (LivingEntityRenderer<LivingEntity, LivingEntityRenderState, EntityModel<? super LivingEntityRenderState>>) source;
        pose = renderer.createRenderState();
        renderer.updateRenderState(mob, pose, 1);
        pose.deathTime = 0;
        pose.hurt = false;
        pose.limbSwingAnimationProgress = mob.limbAnimator.getAnimationProgress();
        pose.limbSwingAmplitude = mob.limbAnimator.getSpeed();
        model = source instanceof AnimalModelAccess ageable
                ? (EntityModel<? super LivingEntityRenderState>) (pose.baby ? ageable.somevisuals$babyModel() : ageable.somevisuals$adultModel())
                : renderer.getModel();
        transforms = (LivingModelAccess) source;
        texture = renderer.getTexture(pose);
    }

    @Override void render(MatrixStack matrices, VertexConsumerProvider.Immediate consumers, Vec3d relative,
                          float sway, int color, int iceColor, float freeze) {
        model.setAngles(pose);
        matrices.push();
        try {
            matrices.translate(relative.x, relative.y, relative.z);
            if (sway != 0) matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(sway));
            // Sample the frost front in world-aligned space so custom animal transforms don't tilt it.
            var inverse = new Matrix4f(matrices.peek().getPositionMatrix()).invert();
            matrices.scale(pose.baseScale, pose.baseScale, pose.baseScale);
            transforms.somevisuals$transform(pose, matrices, pose.bodyYaw, pose.baseScale);
            matrices.scale(-1, -1, 1);
            transforms.somevisuals$scale(pose, matrices);
            matrices.translate(0, -1.501f, 0);
            var layer = RenderLayers.entityTranslucent(texture);
            model.render(matrices, consumers.getBuffer(layer), 0xF000F0, OverlayTexture.DEFAULT_UV, color);
            consumers.draw(layer);
            if ((iceColor >>> 24) != 0) {
                matrices.translate(0, 1.501f - height * .5f, 0);
                matrices.scale(1.03f, 1.02f, 1.03f);
                matrices.translate(0, -(1.501f - height * .5f), 0);
                var frost = RenderLayers.entityTranslucent(FrozenPlayerSnapshot.FROST);
                var output = new FrozenPlayerSnapshot.FrostVertices(consumers.getBuffer(frost), inverse, freeze, 0, -Math.max(.1f, height));
                model.render(matrices, output, 0xF000F0, OverlayTexture.DEFAULT_UV, iceColor);
                consumers.draw(frost);
            }
        } finally {
            matrices.pop();
        }
    }
}
