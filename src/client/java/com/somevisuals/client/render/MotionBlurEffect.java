package com.somevisuals.client.render;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.somevisuals.client.module.ModuleManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.gl.SimpleFramebuffer;
import net.minecraft.client.gl.UniformType;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.util.Identifier;
import org.lwjgl.system.MemoryStack;

import java.util.OptionalInt;

public final class MotionBlurEffect {
    private static final RenderPipeline PIPELINE = RenderPipeline.builder()
            .withLocation(Identifier.of("somevisuals", "motion_blur"))
            .withVertexShader(Identifier.ofVanilla("core/screenquad"))
            .withFragmentShader(Identifier.of("somevisuals", "post/motion_blur"))
            .withSampler("InSampler").withUniform("Motion", UniformType.UNIFORM_BUFFER)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST).withDepthWrite(false).withCull(false)
            .withVertexFormat(VertexFormats.EMPTY, VertexFormat.DrawMode.TRIANGLES).build();
    private static SimpleFramebuffer source;
    private static GpuBuffer uniform;
    private static ClientPlayerEntity player;
    private static long lastFrame;
    private static float yaw, pitch, velocityYaw, velocityPitch, blurX, blurY;

    private MotionBlurEffect() {}

    public static void recordLook(ClientPlayerEntity sourcePlayer, float deltaYaw, float deltaPitch) {
        if (player != sourcePlayer) {
            reset();
            player = sourcePlayer;
        }
        yaw += deltaYaw;
        pitch += deltaPitch;
    }

    public static void draw(MinecraftClient client) {
        var settings = ModuleManager.MOTION_BLUR;
        if (!settings.active() || client.world == null || client.player == null || player != client.player
                || client.gameRenderer.getCamera().getFocusedEntity() != player) {
            reset();
            return;
        }

        long now = System.nanoTime();
        float dt = lastFrame == 0 ? 1f / 60 : Math.clamp((now - lastFrame) / 1_000_000_000f, .001f, .05f);
        lastFrame = now;
        boolean blocked = settings.disableInGui.get() && client.currentScreen != null;
        float limit = settings.maxBlur.get() / 100f;
        var main = client.getFramebuffer();
        float aspect = (float) main.textureWidth / main.textureHeight;
        float strength = settings.strength.get() / 5400f;
        float rawYaw = blocked ? 0 : -yaw / dt;
        float rawPitch = blocked ? 0 : -pitch / dt;
        yaw = pitch = 0;
        float rawLength = (float) Math.hypot(rawYaw, rawPitch);
        if (rawLength * strength > limit) {
            float cap = limit / (rawLength * strength);
            rawYaw *= cap;
            rawPitch *= cap;
        }
        float smooth = settings.smoothness.get();
        float velocityAlpha = 1f - (float) Math.exp(-dt / (.009f + .012f * smooth));
        float directionAlpha = 1f - (float) Math.exp(-dt / (.015f + .017f * smooth));
        velocityYaw += (rawYaw - velocityYaw) * velocityAlpha;
        velocityPitch += (rawPitch - velocityPitch) * velocityAlpha;
        blurX += (velocityYaw * strength - blurX) * directionAlpha;
        blurY += (velocityPitch * strength - blurY) * directionAlpha;
        float magnitude = (float) Math.hypot(blurX, blurY);
        if (blocked || magnitude <= .00025f) return;
        float cap = Math.min(1, limit / magnitude);
        float fade = Math.clamp((magnitude - .00025f) / .00125f, 0, 1);
        fade = fade * fade * (3 - 2 * fade);
        blit(main, blurX * cap / aspect, blurY * cap, settings.samples.get(), fade);
    }

    private static void blit(Framebuffer main, float x, float y, float samples, float fade) {
        int w = main.textureWidth, h = main.textureHeight;
        if (source == null) source = new SimpleFramebuffer("somevisuals_motion_source", w, h, false);
        else if (source.textureWidth != w || source.textureHeight != h) source.resize(w, h);
        var device = RenderSystem.getDevice();
        if (uniform == null) uniform = device.createBuffer(() -> "Some Visuals motion uniform",
                GpuBuffer.USAGE_UNIFORM | GpuBuffer.USAGE_COPY_DST, 16);

        var encoder = device.createCommandEncoder();
        encoder.copyTextureToTexture(main.getColorAttachment(), source.getColorAttachment(), 0, 0, 0, 0, 0, w, h);
        try (var stack = MemoryStack.stackPush()) {
            encoder.writeToBuffer(uniform.slice(), Std140Builder.onStack(stack, 16).putVec4(x, y, samples, fade).get());
        }
        try (var pass = encoder.createRenderPass(() -> "Some Visuals motion blur", main.getColorAttachmentView(), OptionalInt.empty())) {
            pass.setPipeline(PIPELINE);
            pass.bindTexture("InSampler", source.getColorAttachmentView(), RenderSystem.getSamplerCache().get(FilterMode.LINEAR));
            pass.setUniform("Motion", uniform);
            pass.draw(0, 3);
        }
    }

    private static void reset() {
        player = null;
        lastFrame = 0;
        yaw = pitch = velocityYaw = velocityPitch = blurX = blurY = 0;
    }

    public static void close() {
        reset();
        if (source != null) source.delete();
        if (uniform != null) uniform.close();
        source = null;
        uniform = null;
    }
}
