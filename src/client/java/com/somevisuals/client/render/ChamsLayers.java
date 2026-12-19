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

import java.util.LinkedHashMap;

public final class ChamsLayers {
    private static final RenderPipeline PIPELINE = pipeline("chams", "chams_flat", 0);
    private static final java.util.List<RenderPipeline> SHADERS = java.util.stream.IntStream.range(0, 4)
            .mapToObj(i -> pipeline("chams_shader_" + i, "chams", i)).toList();
    private static final LinkedHashMap<Identifier, RenderLayer> LAYERS = new LinkedHashMap<>(32, .75f, true);
    private static final java.util.List<LinkedHashMap<Identifier, RenderLayer>> SHADER_LAYERS = java.util.stream.IntStream.range(0, 4)
            .mapToObj(i -> new LinkedHashMap<Identifier, RenderLayer>(32, .75f, true)).toList();
    private static final java.util.List<RenderPipeline> ITEM_PIPELINES = java.util.stream.IntStream.range(0, 9)
            .mapToObj(i -> pipeline("held_item_chams_" + i, "chams", i, true)).toList();
    private static final java.util.List<LinkedHashMap<Identifier, RenderLayer>> ITEM_LAYERS = java.util.stream.IntStream.range(0, 9)
            .mapToObj(i -> new LinkedHashMap<Identifier, RenderLayer>(8, .75f, true)).toList();

    private ChamsLayers() {}

    private static RenderPipeline pipeline(String name, String shader, int preset) {
        return pipeline(name, shader, preset, false);
    }

    private static RenderPipeline pipeline(String name, String shader, int preset, boolean heldItem) {
        return RenderPipeline.builder()
            .withLocation(Identifier.of("somevisuals", name))
            .withShaderDefine("SV_PATTERN", preset)
            .withShaderDefine("SV_HELD_ITEM", heldItem ? 1 : 0)
             .withVertexShader("core/entity").withFragmentShader(Identifier.of("somevisuals", "core/" + shader))
            .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER).withUniform("Projection", UniformType.UNIFORM_BUFFER)
             .withUniform("Lighting", UniformType.UNIFORM_BUFFER).withUniform("Fog", UniformType.UNIFORM_BUFFER)
             .withUniform("Globals", UniformType.UNIFORM_BUFFER)
            .withSampler("Sampler0").withSampler("Sampler1").withSampler("Sampler2")
            .withBlend(BlendFunction.TRANSLUCENT).withDepthWrite(heldItem).withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
            .withDepthBias(heldItem ? 0f : -1f, heldItem ? 0f : -1f)
            .withVertexFormat(VertexFormats.POSITION_COLOR_TEXTURE_OVERLAY_LIGHT_NORMAL, VertexFormat.DrawMode.QUADS).build();
    }

    public static RenderLayer layer(Identifier texture) {
        return layer(texture, PIPELINE, LAYERS, "somevisuals_chams");
    }

    public static RenderLayer shader(Identifier texture, com.somevisuals.client.module.visual.Visuals.Chams chams) {
        int index = Math.max(0, chams.shader.getModes().indexOf(chams.shader.get()));
        return layer(texture, SHADERS.get(index), SHADER_LAYERS.get(index), "somevisuals_chams_shader_" + index);
    }

    public static RenderLayer heldItem(Identifier atlas, com.somevisuals.client.module.visual.Visuals.Chams chams) {
        int index = 8;
        if (chams.usesShader()) {
            index = Math.max(0, chams.shader.getModes().indexOf(chams.shader.get()));
            if (chams.style.is("Оба")) index += 4;
        }
        return layer(atlas, ITEM_PIPELINES.get(index), ITEM_LAYERS.get(index), "somevisuals_held_item_chams_" + index);
    }

    private static RenderLayer layer(Identifier texture, RenderPipeline pipeline, LinkedHashMap<Identifier, RenderLayer> layers, String name) {
        RenderLayer result = layers.get(texture);
        if (result != null) return result;
        if (layers.size() >= 32) layers.pollFirstEntry();
        result = RenderLayer.of(name, RenderSetup.builder(pipeline)
                .texture("Sampler0", texture).useOverlay().useLightmap().translucent().build());
        layers.put(texture, result);
        return result;
    }
}
