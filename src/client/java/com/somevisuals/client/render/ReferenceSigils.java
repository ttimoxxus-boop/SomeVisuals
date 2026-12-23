package com.somevisuals.client.render;

import com.somevisuals.client.util.Colors;
import net.minecraft.util.math.Vec3d;

final class ReferenceSigils {
    private static final int MINT = 0xFFE6FFD4, ICE = 0xFFBFEAFF;
    private static final double[][] STARS = {{.06,-.66},{.69,-.70},{.19,.28},{-.03,.98},{-.68,-.08},{-.27,-.32}};
    private static final int[][] LINKS = {{0,1},{1,2},{2,3},{3,5},{5,0},{1,5},{5,4},{4,2},{0,2}};

    static void draw(WorldDecor batch, Vec3d c, double r, double thickness,
                     float opacity, float age, boolean runes) {
        if (r < .01 || opacity < .005f) return;
        float alpha = Math.min(1, opacity * 2.4f);
        double width = Math.min(r * .045, thickness * .35);
        double spin = age * .65;
        ring(batch, c, r, width, runes ? MINT : ICE, alpha * (runes ? 1f : .45f));
        ring(batch, c, r * .79, width, MINT, alpha * (runes ? .95f : .48f));
        ring(batch, c, r * .41, width, ICE, alpha * .7f);
        if (runes) {
            ring(batch, c, r * .15, r * .16, ICE, alpha * .30f);
            for (int i = 0; i < 6; i++) {
                double angle = spin + i * Math.TAU / 6;
                stroke(batch, at(c, r * .79, angle), at(c, r * .79, angle + Math.TAU / 3), width * .58, ICE, alpha * .72f);
            }
            for (int i = 0; i < 20; i++) {
                double a = spin + i * Math.TAU / 20;
                Vec3d foot = at(c, r * .84, a), head = at(c, r * .94, a + .04);
                stroke(batch, foot, head, width * .55, MINT, alpha);
                stroke(batch, head, at(c, r * .91, a + .095), width * .48, MINT, alpha);
                if (i % 3 != 0) stroke(batch, foot, at(c, r * .89, a - .075), width * .43, MINT, alpha);
            }
        } else {
            Vec3d[] nodes = new Vec3d[STARS.length];
            for (int i = 0; i < nodes.length; i++) {
                double x = STARS[i][0], z = STARS[i][1];
                nodes[i] = at(c, r * Math.hypot(x, z), Math.atan2(z, x) + spin);
            }
            for (int[] link : LINKS) stroke(batch, nodes[link[0]], nodes[link[1]], width * .62, MINT, alpha * .85f);
            for (Vec3d p : nodes) {
                batch.particle(p, r * .13, "Светлячок", Colors.fade(MINT, alpha * .65f));
                ParticleGeometry.draw(batch, p.add(0, .035, 0), r * .14, "Северные искры", Colors.fade(0xFFFFFFFF, alpha), 0);
            }
        }
        for (int i = 0; i < 8; i++) {
            Vec3d p = at(c, r * (.58 + (i % 4) * .17), i * 2.4 + spin).add(0, .06 + .07 * (i % 3), 0);
            ParticleGeometry.draw(batch, p, r * (.025 + .011 * (i % 3)), "Осколки", Colors.fade(i % 2 == 0 ? ICE : MINT, alpha * .85f), i);
        }
    }

    private static void ring(WorldDecor batch, Vec3d c, double r, double w, int color, float alpha) {
        for (int i = 0; i < 64; i++) {
            double a = i * Math.TAU / 64, b = (i + 1) * Math.TAU / 64;
            WorldEffects.band(batch.out(), batch.matrix(), c, a, b, Math.max(0, r - w), r, 0, alpha, color);
            WorldEffects.band(batch.out(), batch.matrix(), c, a, b, r, r + w, alpha, 0, color);
        }
    }

    private static Vec3d at(Vec3d c, double r, double a) {
        return c.add(Math.cos(a) * r, 0, Math.sin(a) * r);
    }

    private static void stroke(WorldDecor batch, Vec3d a, Vec3d b, double w, int color, float alpha) {
        Vec3d side = b.subtract(a).crossProduct(new Vec3d(0, 1, 0)).normalize().multiply(w);
        batch.quad(a.add(side.multiply(2.5)), b.add(side.multiply(2.5)), b.subtract(side.multiply(2.5)), a.subtract(side.multiply(2.5)), Colors.fade(color, alpha * .16f));
        batch.quad(a.add(side), b.add(side), b.subtract(side), a.subtract(side), Colors.fade(color, alpha));
    }

    static void crystal(WorldDecor batch, Vec3d p, double r, double spin, int color) {
        Vec3d a = p.add(0, r, 0), b = p.add(0, -r, 0);
        Vec3d last = at(p, r * .7, spin);
        for (int i = 1; i <= 4; i++) {
            Vec3d next = at(p, r * .7, spin + i * Math.TAU / 4);
            batch.line(last, next, r * .07, color);
            batch.line(last, a, r * .07, color);
            batch.line(last, b, r * .07, color);
            last = next;
        }
    }
}
