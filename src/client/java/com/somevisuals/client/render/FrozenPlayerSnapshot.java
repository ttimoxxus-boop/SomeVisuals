package com.somevisuals.client.render;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.entity.PlayerEntityRenderer;
import net.minecraft.client.render.entity.model.EntityModelLayers;
import net.minecraft.client.render.entity.model.EntityModelLayer;
import net.minecraft.client.render.entity.model.LoadedEntityModels;
import net.minecraft.client.render.entity.model.PlayerEntityModel;
import net.minecraft.client.render.entity.state.PlayerEntityRenderState;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.texture.NativeImageBackedTexture;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.client.render.OverlayTexture;
import net.minecraft.entity.player.PlayerSkinType;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.Vec3d;

import java.util.Random;

final class FrozenPlayerSnapshot extends FrozenLivingSnapshot {
    static final Identifier FROST = Identifier.of("somevisuals", "kill_effect/frost");
    private static PlayerEntityModel regular, slimModel;
    private final boolean slim;
    private final Identifier skin;
    private final PlayerEntityRenderState pose;

    @SuppressWarnings("unchecked")
    FrozenPlayerSnapshot(MinecraftClient client, AbstractClientPlayerEntity player) {
        super(player);
        var textures = player.getSkin();
        skin = textures.body().texturePath();
        slim = textures.model() == PlayerSkinType.SLIM;
        var renderer = (PlayerEntityRenderer<AbstractClientPlayerEntity>) client.getEntityRenderDispatcher().getRenderer(player);
        pose = renderer.createRenderState();
        renderer.updateRenderState(player, pose, 1f);
        pose.bodyYaw = player.bodyYaw;
        pose.relativeHeadYaw = MathHelper.wrapDegrees(player.headYaw - player.bodyYaw);
        pose.pitch = player.getPitch();
        pose.limbSwingAnimationProgress = player.limbAnimator.getAnimationProgress();
        pose.limbSwingAmplitude = player.limbAnimator.getSpeed();
        pose.isInSneakingPose = player.isInSneakingPose();
        pose.deathTime = 0;
        pose.age = 0;
    }

    static void initialize(MinecraftClient client) {
        if (regular != null) return;
        var models = LoadedEntityModels.copy();
        regular = new PlayerEntityModel(models.getModelPart(EntityModelLayers.PLAYER), false);
        var slimLayer = new EntityModelLayer(Identifier.ofVanilla("player_slim"), EntityModelLayers.PLAYER.name());
        slimModel = new PlayerEntityModel(models.getModelPart(slimLayer), true);
        var image = new NativeImage(64, 64, false);
        var random = new Random(0x1CE);
        for (int y = 0; y < 64; y++) for (int x = 0; x < 64; x++) {
            int sample = random.nextInt(100);
            image.setColorArgb(x, y, sample < 9 ? 0xF5FFFFFF : sample < 21 ? 0xA3DAF7FF : 0x62B8E6FA);
        }
        client.getTextureManager().registerTexture(FROST, new NativeImageBackedTexture(() -> "Kill Effect frost", image));
    }

    @Override void render(MatrixStack matrices, VertexConsumerProvider.Immediate consumers, Vec3d relative,
                float sway, int color, int iceColor, float freeze) {
        var model = slim ? slimModel : regular;
        model.setAngles(pose);
        var skinLayer = RenderLayers.entityTranslucent(skin);
        matrices.push();
        try {
            matrices.translate(relative.x, relative.y, relative.z);
            matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(180f - pose.bodyYaw));
            if (sway != 0) matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(sway));
            matrices.scale(-1f, -1f, 1f);
            matrices.translate(0f, -1.501f, 0f);
            model.render(matrices, consumers.getBuffer(skinLayer), 0xF000F0, OverlayTexture.DEFAULT_UV, color);
            consumers.draw(skinLayer);
            if ((iceColor >>> 24) != 0) {
                matrices.translate(0f, .75f, 0f);
                matrices.scale(1.03f, 1.02f, 1.03f);
                matrices.translate(0f, -.75f, 0f);
                var frostLayer = RenderLayers.entityTranslucent(FROST);
                var output = consumers.getBuffer(frostLayer);
                var inverse = new org.joml.Matrix4f(matrices.peek().getPositionMatrix()).invert();
                model.render(matrices, new FrostVertices(output, inverse, freeze, 1.501f, 1.86f), 0xF000F0, OverlayTexture.DEFAULT_UV, iceColor);
                consumers.draw(frostLayer);
            }
        } finally {
            matrices.pop();
        }
    }

    record FrostVertices(VertexConsumer output, org.joml.Matrix4f inverse, float freeze, float originY, float heightScale) implements VertexConsumer {
        @Override public void vertex(float x, float y, float z, int color, float u, float v, int overlay, int light,
                                     float nx, float ny, float nz) {
            float localY = inverse.m01() * x + inverse.m11() * y + inverse.m21() * z + inverse.m31();
            float height = Math.clamp((originY - localY) / heightScale, 0, 1);
            float opacity = Math.clamp((freeze * 1.125f - height) * 8, 0, 1);
            output.vertex(x, y, z, com.somevisuals.client.util.Colors.fade(color, opacity), u, v, overlay, light, nx, ny, nz);
        }
        @Override public VertexConsumer vertex(float x, float y, float z) { output.vertex(x, y, z); return this; }
        @Override public VertexConsumer color(int r, int g, int b, int a) { output.color(r, g, b, a); return this; }
        @Override public VertexConsumer color(int argb) { output.color(argb); return this; }
        @Override public VertexConsumer texture(float u, float v) { output.texture(u, v); return this; }
        @Override public VertexConsumer overlay(int u, int v) { output.overlay(u, v); return this; }
        @Override public VertexConsumer light(int u, int v) { output.light(u, v); return this; }
        @Override public VertexConsumer normal(float x, float y, float z) { output.normal(x, y, z); return this; }
        @Override public VertexConsumer lineWidth(float width) { output.lineWidth(width); return this; }
    }
}
