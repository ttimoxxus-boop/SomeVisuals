package com.somevisuals.client.render;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.platform.DestFactor;
import com.mojang.blaze3d.platform.SourceFactor;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.blaze3d.vertex.VertexFormatElement;
import com.somevisuals.client.SomeVisualsClient;
import net.minecraft.client.gl.UniformType;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderSetup;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

public final class Render3D {
    static final BlendFunction ADDITIVE = new BlendFunction(SourceFactor.SRC_ALPHA, DestFactor.ONE, SourceFactor.ZERO, DestFactor.ONE);

    private static final Identifier GLOW_SHADER = Identifier.of(SomeVisualsClient.MOD_ID, "core/radial_glow");
    private static final VertexFormat GLOW_FORMAT = VertexFormat.builder()
            .add("Position", VertexFormatElement.POSITION).add("UV0", VertexFormatElement.UV0)
            .add("Color", VertexFormatElement.COLOR).add("GlowProfile", VertexFormatElement.LINE_WIDTH).build();
    private static final RenderLayer RADIAL_GLOW = layer("radial_glow", ADDITIVE,
            VertexFormat.DrawMode.QUADS, GLOW_FORMAT, GLOW_SHADER);
    static final RenderLayer GLOW_TRIANGLES = layer("glow_triangles", ADDITIVE,
            VertexFormat.DrawMode.TRIANGLES, GLOW_FORMAT, GLOW_SHADER);

    private Render3D() {}

    public static RenderLayer radialGlowLayer() {
        return RADIAL_GLOW;
    }

    /** Emits a halo quad. The center is camera-relative; right/up are unit axes of the chosen plane. */
    public static void halo(VertexConsumer out, Matrix4f matrix, Vec3d center, Vec3d right, Vec3d up,
                            double radius, int color) {
        if (!(radius > 0) || color >>> 24 == 0) return;
        patch(out, matrix, center, right.multiply(radius), up.multiply(radius), color, 0);
    }

    static void sprite(VertexConsumer out, Matrix4f matrix, Vec3d center, Vec3d right, Vec3d up,
                       double size, double spin, int lobes, int color) {
        rotatedPatch(out, matrix, center, right, up, size, spin, -3 - lobes, color);
    }

    static void particleSprite(VertexConsumer out, Matrix4f matrix, Vec3d center, Vec3d right, Vec3d up,
                               double size, double spin, int shape, float age, int color) {
        // Integer part selects a silhouette, fractional part drives its lifetime motion.
        rotatedPatch(out, matrix, center, right, up, size, spin, -32 - shape - age * .5f, color);
    }

    private static void rotatedPatch(VertexConsumer out, Matrix4f matrix, Vec3d center, Vec3d right, Vec3d up,
                                     double size, double spin, float profile, int color) {
        if (!(size > 0) || color >>> 24 == 0) return;
        double c = Math.cos(spin) * size, s = Math.sin(spin) * size;
        patch(out, matrix, center, right.multiply(c).add(up.multiply(s)),
                up.multiply(c).subtract(right.multiply(s)), color, profile);
    }

    static void ring(VertexConsumer out, Matrix4f matrix, Vec3d center, double radius, double reach, int color) {
        if (!(radius > 0 && reach > 0) || color >>> 24 == 0) return;
        double extent = radius + reach;
        patch(out, matrix, center, new Vec3d(extent, 0, 0), new Vec3d(0, 0, extent), color, (float) (radius / extent));
    }

    static void beam(VertexConsumer out, Matrix4f matrix, Vec3d start, Vec3d end,
                     Vec3d side, double width, int first, int last) {
        taperedBeam(out, matrix, start, end, side, width, width, first, last);
    }

    static void taperedBeam(VertexConsumer out, Matrix4f matrix, Vec3d start, Vec3d end, Vec3d side,
                            double startWidth, double endWidth, int first, int last) {
        strip(out, matrix, start, end, side.multiply(startWidth), side.multiply(endWidth), first, last, -1);
    }

    static void ribbon(VertexConsumer out, Matrix4f matrix, Vec3d start, Vec3d end, Vec3d left, Vec3d right,
                       int first, int last) {
        strip(out, matrix, start, end, left, right, first, last, -16);
    }

    static void trailWall(VertexConsumer out, Matrix4f matrix, Vec3d start, Vec3d end, Vec3d halfHeight,
                          float glow, int first, int last) {
        strip(out, matrix, start, end, halfHeight, halfHeight, first, last, -20f - glow);
    }

    private static void strip(VertexConsumer out, Matrix4f matrix, Vec3d start, Vec3d end, Vec3d a, Vec3d b,
                              int first, int last, float profile) {
        vertex(out, matrix, start.subtract(a), -1, 0, first, profile);
        vertex(out, matrix, start.add(a), 1, 0, first, profile);
        vertex(out, matrix, end.add(b), 1, 1, last, profile);
        vertex(out, matrix, end.subtract(b), -1, 1, last, profile);
    }

    static void glowVertex(VertexConsumer out, Matrix4f matrix, Vec3d point, int color) {
        vertex(out, matrix, point, 0, 0, color, -2);
    }

    static void particleTriangles(VertexConsumer out, Matrix4f matrix, Vec3d center, Vec3d axis, double width, int color) {
        if (!(width > 0) || color >>> 24 == 0) return;
        Vec3d toward = center.negate().normalize();
        if (toward.lengthSquared() == 0) toward = new Vec3d(0, 0, 1);
        Vec3d up = axis.subtract(toward.multiply(axis.dotProduct(toward))).normalize();
        if (up.lengthSquared() == 0) up = (Math.abs(toward.y) < .95 ? new Vec3d(0, 1, 0) : new Vec3d(1, 0, 0))
                .crossProduct(toward).normalize();
        Vec3d r = toward.crossProduct(up).multiply(width * 2.4);
        Vec3d u = up.multiply(Math.max(width * 2.4, axis.length()));
        Vec3d a = center.subtract(r).subtract(u), b = center.add(r).subtract(u);
        Vec3d c = center.add(r).add(u), d = center.subtract(r).add(u);
        vertex(out, matrix, a, -1, -1, color, 0);
        vertex(out, matrix, b, 1, -1, color, 0);
        vertex(out, matrix, c, 1, 1, color, 0);
        vertex(out, matrix, a, -1, -1, color, 0);
        vertex(out, matrix, c, 1, 1, color, 0);
        vertex(out, matrix, d, -1, 1, color, 0);
    }

    private static void patch(VertexConsumer out, Matrix4f matrix, Vec3d p, Vec3d r, Vec3d u, int color, float profile) {
        vertex(out, matrix, p.subtract(r).subtract(u), -1, -1, color, profile);
        vertex(out, matrix, p.add(r).subtract(u), 1, -1, color, profile);
        vertex(out, matrix, p.add(r).add(u), 1, 1, color, profile);
        vertex(out, matrix, p.subtract(r).add(u), -1, 1, color, profile);
    }

    private static void vertex(VertexConsumer out, Matrix4f matrix, Vec3d p, float u, float v, int color, float profile) {
        out.vertex(matrix, (float) p.x, (float) p.y, (float) p.z).texture(u, v).color(color).lineWidth(profile);
    }

    static RenderLayer colorLayer(String name, BlendFunction blend, VertexFormat.DrawMode mode) {
        return layer(name, blend, mode, VertexFormats.POSITION_COLOR, Identifier.ofVanilla("core/position_color"));
    }

    private static RenderLayer layer(String name, BlendFunction blend, VertexFormat.DrawMode mode,
                                     VertexFormat format, Identifier shader) {
        // State belongs to the pipeline; the next render pass applies its own state.
        RenderPipeline pipeline = RenderPipeline.builder()
                .withLocation(Identifier.of(SomeVisualsClient.MOD_ID, "pipeline/" + name))
                .withVertexShader(shader).withFragmentShader(shader)
                .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
                .withUniform("Projection", UniformType.UNIFORM_BUFFER)
                .withBlend(blend).withCull(false).withDepthWrite(false)
                .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
                .withVertexFormat(format, mode).build();
        return RenderLayer.of("somevisuals_" + name, RenderSetup.builder(pipeline).build());
    }
}
