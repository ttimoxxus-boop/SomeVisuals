package com.somevisuals.client.render;

import com.mojang.blaze3d.pipeline.RenderPipeline;
import net.minecraft.client.gui.ScreenRect;
import net.minecraft.client.gui.render.state.SimpleGuiElementRenderState;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.texture.TextureSetup;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3x2f;

public record ShapeRenderState(
        RenderPipeline pipeline,
        TextureSetup textureSetup,
        Matrix3x2f pose,
        float x, float y, float width, float height,
        float expand, float radius, float param,
        int colorTopLeft, int colorTopRight, int colorBottomRight, int colorBottomLeft,
        @Nullable ScreenRect scissorArea,
        @Nullable ScreenRect bounds
) implements SimpleGuiElementRenderState {

    @Override
    public void setupVertices(VertexConsumer vc) {
        float x0 = x - expand, y0 = y - expand;
        float x1 = x + width + expand, y1 = y + height + expand;
        float l0 = -expand, l1x = width + expand, l1y = height + expand;

        int sw = packSize(width), sh = packSize(height);
        // Two 12-bit fixed-point values fit exactly in a single float vertex attribute.
        float parameters = (packParam(radius) << 12) | packParam(param);

        vertex(vc, x0, y0, l0, l0, sw, sh, parameters, colorTopLeft, colorTopRight);
        vertex(vc, x0, y1, l0, l1y, sw, sh, parameters, colorBottomLeft, colorBottomRight);
        vertex(vc, x1, y1, l1x, l1y, sw, sh, parameters, colorBottomLeft, colorBottomRight);
        vertex(vc, x1, y0, l1x, l0, sw, sh, parameters, colorTopLeft, colorTopRight);
    }

    private void vertex(VertexConsumer vc, float x, float y, float u, float v, int width, int height,
                        float parameters, int left, int right) {
        vc.vertex(pose, x, y).color(left).texture(u, v)
                .overlay(right >>> 16, right & 0xFFFF).light(width, height).lineWidth(parameters);
    }

    private static int packSize(float value) {
        return Math.clamp(Math.round(value * 8f), 1, Short.MAX_VALUE);
    }

    private static int packParam(float value) {
        return Math.clamp(Math.round(value * 16f), 0, 0xFFF);
    }
}
