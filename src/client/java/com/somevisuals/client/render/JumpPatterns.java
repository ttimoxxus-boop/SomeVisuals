package com.somevisuals.client.render;

import com.somevisuals.client.module.visual.GlowModule;
import com.somevisuals.client.util.Colors;
import net.minecraft.util.math.Vec3d;
import net.minecraft.client.render.VertexConsumer;
import com.somevisuals.client.util.Anim;

final class JumpPatterns {
    private static final double[][] STARS = {{-.82,.10},{-.49,-.51},{-.15,-.21},{.15,-.69},{.54,-.34},
            {.83,.25},{.34,.62},{-.20,.38},{-.52,.67}};
    private static final int[][] LINKS = {{0,1},{1,2},{2,3},{3,4},{4,5},{5,6},{6,7},{7,2},{7,8},{8,0}};

    private JumpPatterns() {}

    static void drawHoneycomb(WorldDecor batch, Vec3d center, double radius, double thickness, float age, GlowModule settings) {
        float fade = 1 - smooth((age - .56f) / .44f);
        double angle = age * settings.spin.get() * 1.65;
        double width = .009 + thickness * .10;
        {
            double cell = radius * .201;
            for (int q = -2; q <= 2; q++) for (int r = -2; r <= 2; r++) {
                int ring = Math.max(Math.abs(q), Math.max(Math.abs(r), Math.abs(q + r)));
                if (ring > 2) continue;
                float reveal = smooth((age - ring * .105f) / .30f);
                if (reveal <= 0) continue;
                float wave = (float) (.66 + .34 * Math.cos((age * 3 - ring * .32) * Math.TAU));
                double height = .12 * radius * Math.sin(Math.PI * reveal) * (.55 + ring * .20);
                Vec3d p = rotate(center, Math.sqrt(3) * cell * (q + r * .5), 1.5 * cell * r, angle, height);
                double size = cell * (.28 + .66 * reveal);
                int color = Colors.fade(Colors.lerp(settings.start.get(), settings.end.get(), ring * .38f), fade * reveal * wave);
                for (int i = 0; i < 6; i++) {
                    double a = angle + Math.PI / 6 + i * Math.TAU / 6, b = a + Math.TAU / 6;
                    Vec3d from = p.add(Math.cos(a) * size, 0, Math.sin(a) * size);
                    Vec3d to = p.add(Math.cos(b) * size, 0, Math.sin(b) * size);
                    stroke(batch, from, to, width, color);
                }
                if (settings.accents.get() && ring < 2) ParticleGeometry.draw(batch, p.add(0, .018, 0),
                        size * .29 * wave, "Северные искры", color, angle);
            }
        }
    }

    static void constellation(WorldDecor batch, VertexConsumer out, Vec3d center, double radius, double thickness,
                              float age, GlowModule settings) {
            float fade = 1 - smooth((age - .43f) / .57f);
            double angle = age * settings.spin.get() * 1.65;
            double width = .014 + thickness * .20;
            Vec3d[] points = new Vec3d[STARS.length];
            double spread = radius * (.32 + .68 * Anim.easeOutCubic(age / .55f));
            for (int i = 0; i < points.length; i++) {
                points[i] = rotate(center, STARS[i][0] * spread, STARS[i][1] * spread, angle,
                        radius * (.04 + .14 * Math.sin(Math.PI * age) * (.55 + .45 * Math.sin(age * 7 - i * .82))));
            }
            for (int i = 0; i < LINKS.length; i++) {
                float progress = smooth((age - .035f * i) / .23f);
                if (progress <= 0) continue;
                Vec3d a = points[LINKS[i][0]], b = points[LINKS[i][1]];
                int color = Colors.fade(Colors.lerp(settings.start.get(), settings.end.get(), i / 9f), fade * .86f);
                Vec3d axis = b.subtract(a).normalize();
                Vec3d side = axis.crossProduct(a).normalize();
                if (side.lengthSquared() < .001) side = axis.crossProduct(new Vec3d(0, 1, 0)).normalize();
                Render3D.beam(out, batch.matrix(), a, a.lerp(b, progress), side, width, color, Colors.fade(color, .76f));
                if (settings.accents.get()) {
                    double travel = progress < 1 ? progress : (age * 2.8 + i * .23) % 1;
                    Render3D.halo(out, batch.matrix(), a.lerp(b, travel), batch.right(), batch.up(), radius * .055, color);
                }
            }
            for (int i = 0; i < points.length; i++) {
                float reveal = smooth((age - .025f * i) / .19f);
                double twinkle = .70 + .30 * Math.sin(age * 24 + i * 2.1);
                int color = Colors.fade(Colors.lerp(settings.start.get(), 0xFFFFFFFF, .64f), fade * reveal);
                Render3D.sprite(out, batch.matrix(), points[i], batch.right(), batch.up(),
                        radius * (i == 2 || i == 7 ? .18 : .12) * reveal * twinkle, angle * 1.4 + i, 4, color);
            }
    }

    private static void stroke(WorldDecor batch, Vec3d a, Vec3d b, double width, int color) {
        Vec3d side = b.subtract(a).crossProduct(new Vec3d(0, 1, 0)).normalize().multiply(width);
        batch.quad(a.add(side), b.add(side), b.subtract(side), a.subtract(side), color);
    }

    private static Vec3d rotate(Vec3d c, double x, double z, double a, double height) {
        return c.add(x * Math.cos(a) - z * Math.sin(a), height, x * Math.sin(a) + z * Math.cos(a));
    }

    private static float smooth(float value) {
        float t = Math.clamp(value, 0, 1);
        return t * t * (3 - 2 * t);
    }
}
