package com.somevisuals.client.render;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.gl.UniformType;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderSetup;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.util.Identifier;

final class ShaderOutline {
    private static final java.util.List<RenderLayer> LAYERS = java.util.stream.IntStream.range(0, 8)
            .mapToObj(ShaderOutline::create).toList();

    private static RenderLayer create(int preset) {
        return RenderLayer.of("somevisuals_shader_outline_" + preset, RenderSetup.builder(RenderPipeline.builder()
            .withLocation(Identifier.of("somevisuals", "shader_outline_" + preset))
            .withShaderDefine("SV_PATTERN", preset)
            .withVertexShader(Identifier.of("somevisuals", "core/shader_outline"))
            .withFragmentShader(Identifier.of("somevisuals", "core/shader_outline"))
            .withUniform("Projection", UniformType.UNIFORM_BUFFER).withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withUniform("Globals", UniformType.UNIFORM_BUFFER).withBlend(BlendFunction.TRANSLUCENT)
            .withCull(false).withDepthWrite(false).withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
            .withVertexFormat(VertexFormats.POSITION_COLOR, VertexFormat.DrawMode.QUADS).build()).build());
    }

    static RenderLayer layer() {
        var shader = com.somevisuals.client.module.ModuleManager.BLOCK_HIGHLIGHT.shader;
        return LAYERS.get(Math.max(0, shader.getModes().indexOf(shader.get())));
    }

    private ShaderOutline() {}
}
