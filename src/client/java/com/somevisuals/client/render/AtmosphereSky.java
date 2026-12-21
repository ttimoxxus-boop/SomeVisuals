package com.somevisuals.client.render;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.somevisuals.client.module.ModuleManager;
import com.somevisuals.client.util.Anim;
import net.minecraft.client.gl.UniformType;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderSetup;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.util.Identifier;

public final class AtmosphereSky {
    private static final Anim SKY_FADE = new Anim(0f, 6f);
    private static final Anim FOG_FADE = new Anim(0f, 6f);
    private static final Anim SUN_FADE = new Anim(0f, 6f);
    private static long previousFrame;
    private static double phase;
    private static final Identifier SHADER = Identifier.of("somevisuals", "core/nebula");
    private static final RenderLayer SKY = RenderLayer.of("somevisuals_nebula", RenderSetup.builder(RenderPipeline.builder()
            .withLocation(SHADER).withVertexShader(SHADER).withFragmentShader(SHADER)
            .withUniform("Projection", UniformType.UNIFORM_BUFFER).withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
            .withBlend(BlendFunction.TRANSLUCENT).withCull(false).withDepthWrite(false)
            .withDepthTestFunction(DepthTestFunction.NO_DEPTH_TEST)
            .withVertexFormat(VertexFormats.POSITION_COLOR, VertexFormat.DrawMode.QUADS).build()).build());
    private static final int[][] FACES = {{0,1,3,2}, {4,6,7,5}, {0,4,5,1}, {2,3,7,6}, {0,2,6,4}, {1,5,7,3}};

    private AtmosphereSky() {}

    public static float fog() { return FOG_FADE.to(ModuleManager.ATMOSPHERE.active() && ModuleManager.ATMOSPHERE.fog.get()).get(); }
    public static float sun() { return SUN_FADE.to(ModuleManager.ATMOSPHERE.active() && ModuleManager.ATMOSPHERE.sun.get()).get(); }

    public static void draw() {
        float fade = SKY_FADE.to(ModuleManager.ATMOSPHERE.active()).get();
        if (fade < .004f) return;
        long now = System.nanoTime();
        phase = (phase + Math.min(.05, (now - previousFrame) / 1e9) * ModuleManager.ATMOSPHERE.skySpeed.get() * .22) % Math.TAU;
        previousFrame = now;
        int mode = Math.max(0, ModuleManager.ATMOSPHERE.skyStyle.getModes().indexOf(ModuleManager.ATMOSPHERE.skyStyle.get()));
        if (ModuleManager.ATMOSPHERE.stars.get()) mode |= 16;
        if (ModuleManager.ATMOSPHERE.meteors.get()) mode |= 32;
        // Pack a looping 16-bit phase and the preset + celestial flags into the sky mesh's unused RGB channels.
        int time = (int) (phase / Math.TAU * 65536);
        var mesh = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        for (int[] face : FACES) for (int i : face) {
            mesh.vertex((i & 1) == 0 ? -90 : 90, (i & 2) == 0 ? -90 : 90, (i & 4) == 0 ? -90 : 90)
                    .color(time >> 8, time & 255, mode, Math.round(fade * 255));
        }
        SKY.draw(mesh.end());
    }
}
