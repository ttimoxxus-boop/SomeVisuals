package com.somevisuals.client.render;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.somevisuals.client.util.Colors;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.Vec3d;

final class KillEffectMesh {
    static final RenderLayer SOLID = WorldEffects.layer("kill_effect_color", BlendFunction.TRANSLUCENT, VertexFormat.DrawMode.TRIANGLES);
    static final RenderLayer GLOW = Render3D.GLOW_TRIANGLES;
    static final RenderLayer RIBBON = WorldEffects.layer("kill_effect_ribbon", Render3D.ADDITIVE, VertexFormat.DrawMode.TRIANGLE_STRIP);
    private final VertexConsumer vertices;
    private final MatrixStack.Entry pose;
    private final boolean soft;

    KillEffectMesh(MatrixStack matrices, VertexConsumerProvider.Immediate consumers, RenderLayer layer) {
        vertices = consumers.getBuffer(layer);
        pose = matrices.peek();
        soft = layer == GLOW;
    }

    void vertex(Vec3d p, int color) {
        if (soft) Render3D.glowVertex(vertices, pose.getPositionMatrix(), p, color);
        else vertices.vertex(pose.getPositionMatrix(), (float) p.x, (float) p.y, (float) p.z).color(color);
    }

    void triangle(Vec3d a, Vec3d b, Vec3d c, int ca, int cb, int cc) {
        vertex(a, ca);
        vertex(b, cb);
        vertex(c, cc);
    }

    void quad(Vec3d a, Vec3d b, Vec3d c, Vec3d d, int near, int far) {
        triangle(a, b, c, near, near, far);
        triangle(a, c, d, near, far, far);
    }

    void tube(Vec3d from, Vec3d to, double width, int near, int far) {
        Vec3d axis = to.subtract(from).normalize();
        Vec3d right = axis.crossProduct(Math.abs(axis.y) < .9 ? new Vec3d(0, 1, 0) : new Vec3d(1, 0, 0)).normalize();
        Vec3d up = axis.crossProduct(right);
        for (int i = 0; i < 6; i++) {
            double a = i * Math.PI / 3, b = (i + 1) * Math.PI / 3;
            Vec3d u = right.multiply(Math.cos(a) * width).add(up.multiply(Math.sin(a) * width));
            Vec3d v = right.multiply(Math.cos(b) * width).add(up.multiply(Math.sin(b) * width));
            quad(from.add(u), from.add(v), to.add(v), to.add(u), near, far);
        }
    }

    void ring(Vec3d center, double radius, double width, double tilt, int color) {
        for (int i = 0; i < 56; i++) {
            double a = i * Math.TAU / 56, b = (i + 1) * Math.TAU / 56;
            Vec3d u = radial(a, 1).rotateX((float) tilt), v = radial(b, 1).rotateX((float) tilt);
            quad(center.add(u.multiply(radius)), center.add(v.multiply(radius)), center.add(v.multiply(radius + width)),
                    center.add(u.multiply(radius + width)), color, color & 0xFFFFFF);
        }
    }

    void sphere(Vec3d center, double radius, int color, boolean rim, double phase) {
        Vec3d towardCamera = center.multiply(-1).normalize();
        for (int row = 0; row < 10; row++) for (int col = 0; col < 24; col++) {
            Vec3d a = spherePoint(row, col), b = spherePoint(row, col + 1);
            Vec3d c = spherePoint(row + 1, col + 1), d = spherePoint(row + 1, col);
            Vec3d face = a.add(b).add(c).add(d).normalize();
            double facing = face.dotProduct(towardCamera);
            if (facing < 0) continue;
            float opacity = rim ? (float) (.16 + .84 * (1 - facing) * (1 - facing)) : (float) (.72 + .28 * Math.sin(row * .9 + phase));
            int shade = Colors.fade(color, opacity);
            quad(center.add(a.multiply(radius)), center.add(b.multiply(radius)), center.add(c.multiply(radius)),
                    center.add(d.multiply(radius)), shade, shade);
        }
    }

    private static Vec3d spherePoint(int row, int col) {
        double latitude = Math.PI * row / 10;
        return radial(Math.TAU * col / 24, Math.sin(latitude)).add(0, Math.cos(latitude), 0);
    }

    void shard(Vec3d center, Vec3d axis, double width, int color) {
        if (soft) {
            Render3D.particleTriangles(vertices, pose.getPositionMatrix(), center, axis, width, color);
            return;
        }
        Vec3d u = axis.crossProduct(new Vec3d(0, 1, 0)).normalize().multiply(width);
        if (u.lengthSquared() == 0) u = new Vec3d(width, 0, 0);
        Vec3d v = axis.crossProduct(u).normalize().multiply(width);
        Vec3d[] base = {center.add(u), center.add(v), center.subtract(u), center.subtract(v)};
        Vec3d tip = center.add(axis), tail = center.subtract(axis.multiply(.54));
        for (int i = 0; i < 4; i++) {
            int facet = Colors.fade(color, i % 2 == 0 ? .95f : .48f);
            triangle(base[i], base[(i + 1) % 4], tip, facet, facet, color);
            triangle(base[i], base[(i + 1) % 4], tail, facet, facet, color & 0xFFFFFF);
        }
    }

    static Vec3d radial(double angle, double radius) {
        return new Vec3d(Math.cos(angle) * radius, 0, Math.sin(angle) * radius);
    }

    static int rgb(int color, int rgb) { return (color & 0xFF000000) | rgb; }
    static double unit(double value) { return Math.clamp(value, 0, 1); }
}
