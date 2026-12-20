package com.somevisuals.client.render;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.platform.DestFactor;
import com.mojang.blaze3d.platform.SourceFactor;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.somevisuals.client.util.Colors;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import static com.somevisuals.client.module.ModuleManager.TARGET_ESP;

final class TargetEspRenderer {
    private static final int SEGMENTS = 96;
    private static final double STEP = Math.PI * 2 / SEGMENTS;
    private static final double TAU = Math.PI * 2;
    private static final RenderLayer LAYER = WorldEffects.layer("target_esp", BlendFunction.TRANSLUCENT);
    private static final RenderLayer GLOW = WorldEffects.layer("target_esp_glow",
            new BlendFunction(SourceFactor.SRC_ALPHA, DestFactor.ONE));
    private static final Vec3d WORLD_UP = new Vec3d(0, 1, 0);
    private static LivingEntity target;
    private static long lastHitNs, lastFrameNs;
    private static float alpha;
    private static double phase;
    private static double seconds;
    private static double hitPulse;

    private TargetEspRenderer() {}

    static void onAttack(MinecraftClient client, LivingEntity attacker, Entity entity) {
        if (!TARGET_ESP.active() || attacker != client.player || attacker.isSpectator()
                || !(entity instanceof LivingEntity living) || living == attacker || !living.isAlive()
                || living.isRemoved() || living.isInvisible() || living.isSpectator()
                || living.getEntityWorld() != client.world || !attacker.canSee(living)) return;
        if (target != living) {
            alpha = 0;
            phase = 0;
            lastFrameNs = System.nanoTime();
        }
        target = living;
        hitPulse = 1;
        lastHitNs = System.nanoTime();
    }

    static void validate(MinecraftClient client) {
        if (target != null && (client.player == null || target.isRemoved() || target.getEntityWorld() != client.world)) clear();
    }

    private static void clear() {
        target = null;
        alpha = 0;
        lastFrameNs = 0;
    }

    private static float updateVisibility(long nowNs) {
        float dt = Math.min((nowNs - lastFrameNs) / 1_000_000_000f, .05f);
        lastFrameNs = nowNs;
        boolean active = TARGET_ESP.active() && target.isAlive() && nowNs - lastHitNs < 3_000_000_000L;
        alpha = active ? Math.min(1, alpha + dt / .18f) : Math.max(0, alpha - dt / .35f);
        if (!active && alpha == 0) {
            clear();
            return 0;
        }
        phase += dt * 2.4 * TARGET_ESP.speed.get();
        if (phase > 1_000_000) phase %= TAU;
        seconds += dt * TARGET_ESP.speed.get();
        hitPulse *= Math.exp(-dt * 8);
        return alpha * alpha * (3 - 2 * alpha);
    }

    static void draw(WorldRenderContext context) {
        var client = context.gameRenderer().getClient();
        validate(client);
        if (target == null) return;
        float vis = updateVisibility(System.nanoTime());
        if (vis <= .01f || target.isInvisible() || target.isSpectator() || !client.player.canSee(target)) return;

        float delta = client.getRenderTickCounter().getTickProgress(false);
        Vec3d camera = context.worldState().cameraRenderState.pos;
        Vec3d feet = target.getLerpedPos(delta).subtract(camera);
        double height = target.getHeight();
        double width = target.getWidth();
        double radius = Math.max(.18, width * .85) * TARGET_ESP.radiusScale.get() * (.90 + .10 * vis + .07 * hitPulse);
        var orientation = context.worldState().cameraRenderState.orientation;
        Vec3d right = WorldDecor.axis(new Vector3f(1, 0, 0).rotate(orientation));
        Vec3d up = WorldDecor.axis(new Vector3f(0, 1, 0).rotate(orientation));
        Matrix4f matrix = context.matrices().peek().getPositionMatrix();
        Mesh main = new Mesh(matrix, vis);
        Mesh glow = new Mesh(matrix, vis);
        int first = TARGET_ESP.color1.get();
        int second = TARGET_ESP.color2.get();

        switch (TARGET_ESP.mode.get()) {
            case "Wave" -> wave(main, glow, feet, height, radius, first, second, phase, hitPulse, right, up);
            case "Ghost" -> ghost(main, glow, feet, height, radius, first, second, phase, hitPulse, right, up);
            case "Cube" -> cube(main, glow, feet, height, width, radius, first, second, phase, hitPulse, right, up);
            case "Crystals" -> crystals(main, glow, feet, height, radius, first, second, phase, hitPulse, right, up);
            case "Argent" -> argent(main, glow, feet, height, radius, right, up, phase, hitPulse);
            case "Glass Trails" -> glassTrails(main, glow, feet, height, radius, right, up, phase, hitPulse);
            case "Shuriken" -> shuriken(main, glow, feet, height, width, radius, first, second, right, up, phase, hitPulse);
            case "Lightning" -> lightning(glow, feet, height, width, first, seconds, hitPulse, vis);
            default -> ring(main, glow, feet, radius, first, second, phase, hitPulse, right, up);
        }
        main.flush(LAYER);
        glow.flush(GLOW);
    }

    // ---------------------------------------------------------------------
    // Modes
    // ---------------------------------------------------------------------

    private static void ring(Mesh main, Mesh glow, Vec3d feet, double radius, int first, int second,
                             double phase, double hitPulse, Vec3d right, Vec3d up) {
        double r = radius * (1 + .04 * Math.sin(phase * 1.1)) * (1 + .04 * hitPulse);
        Vec3d center = feet.add(0, .045, 0);
        int firstLight = lighten(first, .35f), secondLight = lighten(second, .35f);

        groundRing(glow, center.add(0, .001, 0), r * 1.02, r * .26, first, second, phase, .11f, false, .75f);
        groundRing(main, center, r, r * .11, first, second, phase, .85f, false, 1.5f);
        groundRing(main, center.add(0, .004, 0), r, r * .030, firstLight, secondLight, phase, .95f, false, 1.2f);
        groundRing(glow, center.add(0, .005, 0), r, r * .06, firstLight, secondLight, phase, .22f, false, .8f);
        groundRing(main, center.add(0, .002, 0), r * 1.24, r * .022, lighten(first, .5f), lighten(second, .5f),
                phase * 1.7, .62f, true, 1.1f);
        groundRing(glow, center.add(0, .002, 0), r * 1.24, r * .05, first, second, phase * 1.7, .16f, true, .8f);
        groundRing(main, center.add(0, .002, 0), r * .80, r * .016, second, first, -phase * 1.4, .48f, false, 1.1f);

        int motes = 5;
        for (int i = 0; i < motes; i++) {
            double angle = phase * 1.15 + i * TAU / motes;
            double mr = r * (1.0 + .05 * Math.sin(phase * 1.3 + i * 1.7));
            double my = .07 + .07 * Math.sin(phase * 2.0 + i * 1.9);
            Vec3d p = center.add(Math.cos(angle) * mr, my, Math.sin(angle) * mr);
            int c = Colors.lerp(firstLight, secondLight, (float) (.5 + .5 * Math.cos(angle - phase)));
            double sz = radius * (.022 + .008 * Math.sin(phase * 3 + i));
            circle(glow, p, right, up, sz * 2.4, Colors.fade(c, .20f));
            diamond(main, p, right, up, sz, lighten(c, .5f));
            diamond(glow, p, right, up, sz * .7, Colors.fade(c, .55f));
        }
        hitRing(main, glow, feet, radius, first, second, phase, hitPulse);
    }

    private static void wave(Mesh main, Mesh glow, Vec3d feet, double height, double radius, int first, int second,
                             double phase, double hitPulse, Vec3d right, Vec3d up) {
        double pulseR = 1 + .05 * hitPulse;
        waveLayer(main, glow, feet, height, radius * pulseR, first, second, phase, 1f, 0, right, up, hitPulse);
        waveLayer(main, glow, feet, height, radius * pulseR * 1.04, first, second, phase + 1.55, .48f, 1.3,
                right, up, hitPulse * .7);
        hitRing(main, glow, feet, radius, first, second, phase, hitPulse);
    }

    private static void waveLayer(Mesh main, Mesh glow, Vec3d feet, double height, double radius, int first, int second,
                                  double phase, float strength, double offset, Vec3d right, Vec3d up, double hitPulse) {
        double travel = Math.max(.02, height - .06);
        int n = SEGMENTS;
        Vec3d[] crest = new Vec3d[n];
        double[] crestY = new double[n];
        double[] radii = new double[n];
        for (int i = 0; i < n; i++) {
            double a = i * TAU / n;
            double y = .05 + travel * (.5 + .5 * Math.sin(phase + .38 * Math.sin(a * 3 + phase * 1.2 + offset)));
            double rr = radius * (1 + .025 * Math.sin(a * 4 + phase * 1.5 + offset));
            crestY[i] = y;
            radii[i] = rr;
            crest[i] = feet.add(Math.cos(a) * rr, y, Math.sin(a) * rr);
        }

        int verticalLanes = 5;
        double tailFactor = Math.max(.10, travel * .32 * (.55 + .45 * Math.sin(phase * .5 + offset)));
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            double a = i * TAU / n, b = j * TAU / n;
            double yA = crestY[i], yB = crestY[j];
            double tailA = Math.max(.04, yA - tailFactor);
            double tailB = Math.max(.04, yB - tailFactor);
            int ca = tint(first, second, a - phase + offset);
            int cb = tint(first, second, b - phase + offset);
            Vec3d prevA = null, prevB = null;
            int prevCa = 0, prevCb = 0;
            for (int k = 0; k <= verticalLanes; k++) {
                double t = k / (double) verticalLanes;
                Vec3d pa = feet.add(Math.cos(a) * radii[i], tailA + (yA - tailA) * t, Math.sin(a) * radii[i]);
                Vec3d pb = feet.add(Math.cos(b) * radii[j], tailB + (yB - tailB) * t, Math.sin(b) * radii[j]);
                double fadeT = Math.pow(t, 1.6);
                int colorA = Colors.fade(ca, (float) (strength * (.06 + .62 * fadeT)));
                int colorB = Colors.fade(cb, (float) (strength * (.06 + .62 * fadeT)));
                if (k > 0) main.quad(prevA, pa, pb, prevB, prevCa, colorA, colorB, prevCb);
                prevA = pa;
                prevB = pb;
                prevCa = colorA;
                prevCb = colorB;
            }
        }

        double[] widths = new double[n];
        for (int i = 0; i < n; i++) {
            widths[i] = radius * (.075 + .012 * Math.sin(i * TAU / n * 3 + phase * 2 + offset));
        }
        Shade crestShade = (along, across) -> {
            double a = along * TAU;
            int base = tint(first, second, a - phase + offset);
            double prof = Math.max(0, 1 - across * across);
            int c = Colors.lerp(base, (base & 0xFF000000) | 0xFFFFFF, (float) (.30 + .55 * prof));
            float alpha = (float) (strength * (.25 + .65 * prof)
                    * (.88 + .12 * Math.sin(along * TAU * 4 + phase * 2 + offset)));
            return Colors.fade(c, alpha);
        };
        ribbon(main, crest, widths, true, 8, crestShade, up);
        Shade crestGlow = (along, across) -> {
            double prof = Math.max(0, 1 - Math.abs(across));
            return argb(235, 245, 255, (float) (strength * .22 * prof * prof));
        };
        ribbon(glow, crest, scale(widths, 1.9), true, 4, crestGlow, up);

        int drops = 7;
        for (int i = 0; i < drops; i++) {
            double a = (i + .5) * TAU / drops + phase * .25;
            int idx = (int) Math.floor(a / TAU * n) % n;
            if (idx < 0) idx += n;
            Vec3d p = crest[idx].add(0, .02 + .03 * Math.sin(phase * 2.4 + i * 1.7), 0);
            int c = tint(first, second, a - phase + offset);
            double sz = radius * (.018 + .010 * (.5 + .5 * Math.sin(phase * 2.1 + i * 2.3)));
            diamond(glow, p, right, up, sz * 2.2, Colors.fade(lighten(c, .4f), .25f * strength));
            diamond(main, p, right, up, sz, Colors.fade(lighten(c, .7f), .85f * strength));
        }
    }

    private static void ghost(Mesh main, Mesh glow, Vec3d feet, double height, double radius, int first, int second,
                              double phase, double hitPulse, Vec3d right, Vec3d up) {
        hitRing(main, glow, feet, radius, first, second, phase, hitPulse);
        double pulse = 1 + .05 * hitPulse;
        int wisps = 3;
        for (int w = 0; w < wisps; w++) {
            final int wi = w;
            double headAngle = phase * .9 + w * TAU / wisps;
            double orbitR = radius * (1.56 + .10 * Math.sin(w * 2.1 + phase * .5)) * pulse;
            int n = 40;
            double span = 1.15;
            Vec3d[] pts = new Vec3d[n];
            double[] widths = new double[n];
            for (int i = 0; i < n; i++) {
                double t = i / (double) (n - 1);
                double angle = headAngle - span * (1 - t);
                double y = height * (.52 + .26 * Math.sin(angle * 2 + w * 2.1 + phase * .45));
                double rr = orbitR * (1 + .04 * Math.sin(angle * 2 + w));
                pts[i] = feet.add(Math.cos(angle) * rr, y, Math.sin(angle) * rr);
                double base = Math.pow(t, 1.35);
                double cap = t > .86 ? Math.sqrt(Math.max(0, 1 - Math.pow((t - .86) / .14, 2))) : 1;
                widths[i] = radius * (.125 * base * cap + .006);
            }
            Shade tailShade = (along, across) -> {
                double prof = Math.max(0, 1 - across * across);
                int base = Colors.lerp(second, first, (float) along);
                base = lighten(base, (float) (.25 + .55 * prof));
                float alpha = (float) (Math.pow(along, 1.55) * (.16 + .62 * prof)
                        * (.85 + .15 * Math.sin(along * 20 - phase * 5 + wi * 2)));
                return Colors.fade(base, alpha);
            };
            ribbon(main, pts, widths, false, 8, tailShade, up);
            Shade tailGlow = (along, across) -> {
                double prof = Math.max(0, 1 - Math.abs(across));
                float alpha = (float) (Math.pow(along, 1.8) * .22 * prof * prof);
                return Colors.fade(lighten(tint(first, second, headAngle), .55f), alpha);
            };
            ribbon(glow, pts, scale(widths, 1.7), false, 4, tailGlow, up);

            for (int k = 0; k < 4; k++) {
                double t = .30 + k * .17;
                int idx = Math.min(n - 1, (int) (t * (n - 1)));
                Vec3d p = pts[idx];
                int c = lighten(Colors.lerp(second, first, (float) t), .4f);
                double sz = radius * (.035 + .015 * t);
                circle(glow, p, right, up, sz * 1.8, Colors.fade(c, .22f * (float) t));
                diamond(main, p, right, up, sz * .9, Colors.fade(c, .75f * (float) t));
                diamond(glow, p, right, up, sz * .55, Colors.fade(lighten(c, .5f), .6f * (float) t));
            }

            Vec3d head = pts[n - 1];
            int hc = lighten(Colors.lerp(second, first, .85f), .25f);
            double hs = radius * (.19 + .03 * hitPulse);
            double flick = .92 + .08 * Math.sin(phase * 6 + w * 2.3);
            circle(glow, head, right, up, hs * 2.3 * flick, Colors.fade(hc, .10f + .08f * (float) hitPulse));
            circle(glow, head, right, up, hs * 1.45, Colors.fade(hc, .20f));
            circle(main, head, right, up, hs * .68, Colors.fade(lighten(hc, .55f), .85f));
            circle(glow, head, right, up, hs * .52, Colors.fade(0xFFFFFFFF, .55f));
            diamond(glow, head, right, up, hs * .55 * flick, argb(255, 255, 255, .5f));
        }
    }

    private static void cube(Mesh main, Mesh glow, Vec3d feet, double height, double width, double radius,
                             int first, int second, double phase, double hitPulse, Vec3d right, Vec3d up) {
        hitRing(main, glow, feet, radius, first, second, phase, hitPulse);
        double angle = .24 * Math.sin(phase);
        Vec3d center = feet.add(0, height * .54, 0);
        double r = Math.max(radius, height * .42);
        Vec3d x = right.multiply(Math.cos(angle)).add(up.multiply(Math.sin(angle)));
        Vec3d y = up.multiply(Math.cos(angle)).subtract(right.multiply(Math.sin(angle)));
        for (int i = 0; i < 4; i++) {
            double sx = (i & 1) == 0 ? r : -r, sy = (i & 2) == 0 ? r : -r;
            Vec3d corner = center.add(x.multiply(sx)).add(y.multiply(sy));
            Vec3d a = corner.subtract(x.multiply(sx * .48)), b = corner.subtract(y.multiply(sy * .48));
            Vec3d bendStart = corner.subtract(x.multiply(sx * .13)), bendEnd = corner.subtract(y.multiply(sy * .13));
            int color = tint(first, second, phase + i * Math.PI / 2);
            oldGlowStroke(main, a, bendStart, .035 * r, color);
            Vec3d previous = bendStart;
            for (int step = 1; step <= 5; step++) {
                double t = step / 5.0;
                Vec3d next = bendStart.lerp(corner, t).lerp(corner.lerp(bendEnd, t), t);
                oldGlowStroke(main, previous, next, .035 * r, color);
                previous = next;
            }
            oldGlowStroke(main, bendEnd, b, .035 * r, color);
            firefly(main, a, .064 * r, right, up, Colors.fade(color, .6f));
            firefly(main, b, .064 * r, right, up, Colors.fade(color, .6f));
        }
    }

    private static void oldGlowStroke(Mesh mesh, Vec3d from, Vec3d to, double width, int color) {
        line(mesh, from, to, width * 3.4, Colors.fade(color, .07f));
        line(mesh, from, to, width * 1.8, Colors.fade(color, .20f));
        line(mesh, from, to, width, lighten(color, .42f));
    }

    private static void firefly(Mesh mesh, Vec3d center, double size, Vec3d right, Vec3d up, int color) {
        int edge = Colors.fade(color, 0);
        int segments = 12;
        Vec3d prev = center.add(right.multiply(size));
        for (int i = 1; i <= segments; i++) {
            double angle = i * TAU / segments;
            Vec3d next = center.add(right.multiply(Math.cos(angle) * size)).add(up.multiply(Math.sin(angle) * size));
            mesh.quad(center, prev, next, center, color, edge, edge, color);
            prev = next;
        }
    }

    private static void crystals(Mesh main, Mesh glow, Vec3d feet, double height, double radius, int first, int second,
                                 double phase, double hitPulse, Vec3d right, Vec3d up) {
        hitRing(main, glow, feet, radius, first, second, phase, hitPulse);
        double pulse = 1 + .05 * hitPulse;
        int count = 8;
        Vec3d lightDir = new Vec3d(-.38, .78, -.50).normalize();
        for (int i = 0; i < count; i++) {
            double a = phase * .78 + i * TAU / count;
            double rr = radius * (1.36 + .22 * ((i % 3) / 2.0)) * pulse;
            double y = height * (.5 + .30 * Math.sin(a * 2 + i * .9));
            Vec3d center = feet.add(Math.cos(a) * rr, y, Math.sin(a) * rr);
            double size = radius * (.105 + (i % 3) * .042) * pulse * (1 + .06 * Math.sin(phase * 2 + i));
            int color = tint(first, second, a + i * .7);
            circle(glow, center, right, up, size * 2.3, Colors.fade(color, .10f + .06f * (float) hitPulse));

            Vec3d axis = new Vec3d(Math.cos(a) * .42, 1, Math.sin(a) * .42).normalize();
            Vec3d uAxis = axis.crossProduct(new Vec3d(0, 0, 1));
            if (uAxis.lengthSquared() < 1e-4) uAxis = axis.crossProduct(new Vec3d(1, 0, 0));
            uAxis = uAxis.normalize();
            Vec3d vAxis = axis.crossProduct(uAxis).normalize();
            double spin = phase * 1.1 + i * 1.3;
            Vec3d top = center.add(axis.multiply(size * 1.75));
            Vec3d bottom = center.subtract(axis.multiply(size * 1.75));
            Vec3d[] equator = new Vec3d[4];
            for (int k = 0; k < 4; k++) {
                double ang = spin + k * Math.PI / 2;
                equator[k] = center.add(uAxis.multiply(Math.cos(ang) * size * .82))
                        .add(vAxis.multiply(Math.sin(ang) * size * .82));
            }
            for (int k = 0; k < 4; k++) {
                Vec3d p = equator[k], q = equator[(k + 1) & 3];
                Vec3d nTop = p.subtract(top).crossProduct(q.subtract(top));
                if (nTop.dotProduct(top.add(p).add(q).multiply(1.0 / 3).subtract(center)) < 0) nTop = nTop.negate();
                nTop = nTop.lengthSquared() < 1e-9 ? axis : nTop.normalize();
                float shadeTop = (float) (.34 + .66 * Math.max(0, nTop.dotProduct(lightDir)));
                int cTop = lighten(color, shadeTop * .55f);
                int cTopBright = lighten(cTop, .25f);
                float topAlpha = .58f + .22f * shadeTop;
                main.quad(top, p, q, q, Colors.fade(cTopBright, topAlpha), Colors.fade(cTop, topAlpha),
                        Colors.fade(cTop, topAlpha), Colors.fade(cTop, topAlpha));

                Vec3d nBot = q.subtract(bottom).crossProduct(p.subtract(bottom));
                if (nBot.dotProduct(bottom.add(p).add(q).multiply(1.0 / 3).subtract(center)) < 0) nBot = nBot.negate();
                nBot = nBot.lengthSquared() < 1e-9 ? axis.negate() : nBot.normalize();
                float shadeBot = (float) (.22 + .55 * Math.max(0, nBot.dotProduct(lightDir)));
                int cBot = lighten(color, shadeBot * .45f);
                float botAlpha = .40f + .16f * shadeBot;
                main.quad(bottom, q, p, p, Colors.fade(cBot, botAlpha), Colors.fade(cBot, botAlpha),
                        Colors.fade(cBot, botAlpha), Colors.fade(cBot, botAlpha));

                line(main, top, p, Math.max(.004, size * .045), Colors.fade(lighten(color, .55f), .35f));
                line(glow, top, p, Math.max(.006, size * .08), Colors.fade(lighten(color, .5f), .12f));
            }
            double glint = .85 + .15 * Math.sin(phase * 5 + i * 2.2);
            diamond(glow, top, right, up, size * .42 * glint, Colors.fade(lighten(color, .8f), .45f));
            diamond(glow, top, right, up, size * .24, argb(255, 255, 255, .65f));
            diamond(main, center, right, up, size * .26, Colors.fade(lighten(color, .75f), .35f));
        }

        int dust = 10;
        for (int i = 0; i < dust; i++) {
            double a = phase * 1.1 + i * TAU / dust;
            double rr = radius * (1.52 + .10 * Math.sin(i * 2.7 + phase));
            double y = height * (.48 + .34 * Math.sin(a * 2 + i * 1.3));
            Vec3d p = feet.add(Math.cos(a) * rr, y, Math.sin(a) * rr);
            int c = tint(first, second, a);
            double sz = radius * (.015 + .008 * (.5 + .5 * Math.sin(phase * 3 + i)));
            diamond(glow, p, right, up, sz * 2.0, Colors.fade(lighten(c, .4f), .16f));
            diamond(main, p, right, up, sz * .7, Colors.fade(lighten(c, .6f), .55f));
        }
    }

    private static void argent(Mesh main, Mesh glow, Vec3d feet, double height, double radius,
                               Vec3d right, Vec3d up, double phase, double hitPulse) {
        double pulse = 1 + .055 * hitPulse;
        double centerY = height * .55;
        Vec3d forward = up.crossProduct(right).normalize();
        double rA = radius * 2.0 * pulse;
        double tiltA = .86 + .05 * Math.sin(phase * .7);
        double yawA = .78 + .55 * Math.sin(phase * .55);
        chromeLoop(main, glow, feet.add(0, centerY + height * .015 * Math.sin(phase * .8), 0),
                rA, tiltA, yawA, radius * .175, phase, hitPulse, 0, forward);

        double rB = radius * 1.55 * pulse;
        double tiltB = -.92 - .05 * Math.sin(phase * .63 + 1.1);
        double yawB = -.78 + .50 * Math.sin(phase * .47 + 2.0);
        chromeLoop(main, glow, feet.add(0, centerY - height * .02, 0),
                rB, tiltB, yawB, radius * .13, phase + 1.7, hitPulse, 1, forward);
    }

    private static void chromeLoop(Mesh main, Mesh glow, Vec3d center, double orbitRadius, double tilt, double yaw,
                                   double halfWidth, double phase, double hitPulse, double offset, Vec3d forward) {
        double ct = Math.cos(tilt), st = Math.sin(tilt), cy = Math.cos(yaw), sy = Math.sin(yaw);
        Vec3d u = new Vec3d(ct * cy, st, -ct * sy);
        Vec3d v = new Vec3d(sy, 0, cy);
        int n = 88;
        Vec3d[] points = new Vec3d[n];
        double[] widths = new double[n];
        for (int i = 0; i < n; i++) {
            double a = i * TAU / n;
            double wobble = 1 + .075 * Math.sin(a * 3 + phase * .8 + offset) + .045 * Math.sin(a * 2 - phase * .55 + offset * 2);
            points[i] = center.add(u.multiply(Math.cos(a) * orbitRadius * wobble))
                    .add(v.multiply(Math.sin(a) * orbitRadius * wobble));
            double depth = points[i].subtract(center).dotProduct(forward) / Math.max(1e-4, orbitRadius);
            double widthFactor = Math.clamp(1 - .32 * depth, .66, 1.36);
            widths[i] = halfWidth * widthFactor
                    * (.92 + .08 * Math.sin(a * 3 - phase * .9 + offset) + .04 * Math.sin(a * 5 + phase * .6));
        }
        int[] chromeStops = {
                argb(84, 99, 124, .86f), argb(132, 150, 177, .97f), argb(198, 213, 232, 1f),
                argb(244, 249, 255, 1f), argb(255, 255, 255, 1f), argb(255, 255, 255, 1f),
                argb(250, 253, 255, 1f), argb(216, 229, 245, 1f), argb(170, 186, 208, 1f),
                argb(124, 140, 166, .96f), argb(82, 97, 121, .82f)
        };
        Shade chrome = (along, across) -> {
            int base = ramp(chromeStops, across * .5 + .5);
            double shimmer = .5 + .5 * Math.sin(along * TAU * 2 + phase * 1.6 + offset);
            double glint = .5 + .5 * Math.sin(along * TAU * 3 - phase * 2.2 + offset * 2);
            float lift = (float) (.04 * shimmer + .05 * glint + .12 * hitPulse);
            return lighten(base, lift);
        };
        ribbon(main, points, widths, true, 12, chrome, WORLD_UP);

        Shade shine = (along, across) -> {
            double core = Math.max(0, 1 - Math.abs(across - .05) * 1.9);
            double pulse = .5 + .5 * Math.sin(along * TAU * 2 + phase * 2.0 + offset);
            float alpha = (float) ((.14 + .18 * pulse + .16 * hitPulse) * core * core);
            return argb(235, 246, 255, alpha);
        };
        ribbon(glow, points, scale(widths, .52), true, 4, shine, WORLD_UP);

        Shade halo = (along, across) -> {
            double edge = Math.pow(Math.abs(across), 2.2);
            float alpha = (float) ((.055 + .035 * hitPulse) * (1 - edge * .6));
            return argb(196, 220, 246, alpha);
        };
        ribbon(glow, points, scale(widths, 1.75), true, 3, halo, WORLD_UP);
    }

        private static void glassTrails(Mesh main, Mesh glow, Vec3d feet, double height, double radius,
                                    Vec3d right, Vec3d up, double phase, double hitPulse) {
        int count = 4;
        double pulse = 1 + .05 * hitPulse;
        int rings = 16;
        int sides = 12;
        for (int b = 0; b < count; b++) {
            final int bi = b;
            double headAngle = phase * .78 + b * TAU / count + .35 * Math.sin(b * 2.3);
            double orbitR = radius * (1.42 + .10 * Math.sin(b * 1.9 + phase * .4)) * pulse;
            double baseY = height * (.58 + .09 * Math.sin(phase * .62 + b * 1.37));
            double span = .88 + .07 * Math.sin(b * 1.3);
            double maxR = radius * (.190 + .015 * Math.sin(b * 2.0 + 1.0)) * pulse;

            Vec3d[] centers = new Vec3d[rings + 1];
            Vec3d[] sideA = new Vec3d[rings + 1];
            Vec3d[] sideB = new Vec3d[rings + 1];
            double[] radii = new double[rings + 1];
            double[] param = new double[rings + 1];
            for (int i = 0; i <= rings; i++) {
                double s = i / (double) rings;
                param[i] = s;
                double angle = headAngle - span * (1 - s);
                double rr = orbitR * (1 + .05 * Math.sin(angle * 2 + bi));
                double y = baseY + height * .06 * Math.sin(angle * 2 + bi * 1.7 + phase * .5);
                centers[i] = feet.add(Math.cos(angle) * rr, y, Math.sin(angle) * rr);
                double prof = s < .58 ? Math.pow(s / .58, .78)
                        : Math.sqrt(Math.max(0, 1 - Math.pow((s - .58) / .42, 2)));
                radii[i] = maxR * prof;
            }
            for (int i = 0; i <= rings; i++) {
                Vec3d prev = centers[Math.max(0, i - 1)];
                Vec3d next = centers[Math.min(rings, i + 1)];
                Vec3d tangent = next.subtract(prev);
                double s = param[i];
                double angle = headAngle - span * (1 - s);
                Vec3d radial = new Vec3d(Math.cos(angle), 0, Math.sin(angle));
                Vec3d s1 = radial.subtract(tangent.multiply(
                        radial.dotProduct(tangent) / Math.max(1e-9, tangent.lengthSquared())));
                if (s1.lengthSquared() < 1e-9) s1 = radial;
                s1 = s1.normalize();
                Vec3d s2 = tangent.crossProduct(s1);
                if (s2.lengthSquared() < 1e-9) s2 = up;
                sideA[i] = s1;
                sideB[i] = s2.normalize();
            }

            for (int layer = 0; layer < 2; layer++) {
                boolean glowLayer = layer == 1;
                double inflate = glowLayer ? 1.10 : 1.0;
                for (int i = 0; i < rings; i++) {
                    double s0 = param[i], s1p = param[i + 1];
                    for (int j = 0; j < sides; j++) {
                        double a0 = j * TAU / sides, a1 = (j + 1) * TAU / sides;
                        Vec3d n00 = sideA[i].multiply(Math.cos(a0)).add(sideB[i].multiply(Math.sin(a0)));
                        Vec3d n01 = sideA[i].multiply(Math.cos(a1)).add(sideB[i].multiply(Math.sin(a1)));
                        Vec3d n10 = sideA[i + 1].multiply(Math.cos(a0)).add(sideB[i + 1].multiply(Math.sin(a0)));
                        Vec3d n11 = sideA[i + 1].multiply(Math.cos(a1)).add(sideB[i + 1].multiply(Math.sin(a1)));
                        Vec3d p00 = centers[i].add(n00.multiply(radii[i] * inflate));
                        Vec3d p01 = centers[i].add(n01.multiply(radii[i] * inflate));
                        Vec3d p10 = centers[i + 1].add(n10.multiply(radii[i + 1] * inflate));
                        Vec3d p11 = centers[i + 1].add(n11.multiply(radii[i + 1] * inflate));
                        int c00 = glassColor(n00, p00, right, up, s0, bi, phase, hitPulse, glowLayer);
                        int c01 = glassColor(n01, p01, right, up, s0, bi, phase, hitPulse, glowLayer);
                        int c10 = glassColor(n10, p10, right, up, s1p, bi, phase, hitPulse, glowLayer);
                        int c11 = glassColor(n11, p11, right, up, s1p, bi, phase, hitPulse, glowLayer);
                        if (glowLayer) glow.quad(p00, p01, p11, p10, c00, c01, c11, c10);
                        else main.quad(p00, p01, p11, p10, c00, c01, c11, c10);
                    }
                }
            }

            Vec3d head = centers[rings - 2].add(up.multiply(maxR * .25));
            double glint = .55 + .15 * Math.sin(phase * 3 + bi * 1.9);
            Vec3d glintPos = head.add(right.multiply(-maxR * .18));
            diamond(glow, glintPos, right, up, maxR * glint * 1.45,
                    argb(255, 250, 255, .16f + .12f * (float) hitPulse));
            diamond(glow, glintPos, right, up, maxR * glint * .78,
                    argb(255, 255, 255, .36f + .18f * (float) hitPulse));
            diamond(main, glintPos, right, up, maxR * glint * .30, argb(255, 255, 255, .78f));

            for (int k = 0; k < 3; k++) {
                double tt = .22 + k * .21;
                int idx = Math.min(rings, (int) (tt * rings));
                Vec3d p = centers[idx].add(up.multiply(Math.sin(phase * 2 + k * 2 + bi) * maxR * .75))
                        .add(right.multiply(Math.cos(phase * 1.7 + k + bi) * maxR * .65));
                double size = maxR * (.16 + .08 * Math.sin(phase * 3 + k + bi));
                diamond(glow, p, right, up, Math.max(.008, size * 2.0),
                        argb(240, 248, 255, .16f + .10f * (float) hitPulse));
                diamond(main, p, right, up, Math.max(.004, size * .7), argb(255, 255, 255, .55f));
            }
        }
    }

    private static int glassColor(Vec3d normal, Vec3d point, Vec3d right, Vec3d up, double along, int index,
                                  double phase, double hitPulse, boolean glowLayer) {
        Vec3d view = point.lengthSquared() < 1e-9 ? new Vec3d(0, 0, 1) : point.normalize();
        Vec3d toCamera = view.negate();
        Vec3d light = right.multiply(-.45).add(up.multiply(.80)).add(toCamera.multiply(.55)).normalize();
        Vec3d half = light.add(toCamera).normalize();
        double facing = normal.dotProduct(view);
        double front = facing < 0 ? 1 : 0;
        double absFacing = Math.abs(facing);
        double rim = Math.pow(Math.max(0, 1 - absFacing), 1.55);
        double spec = Math.pow(Math.max(0, normal.dotProduct(half)), 12);
        double wave = .5 + .5 * Math.sin(along * 5.5 + phase * .35 + index * 2.1);
        int green = argb(152, 236, 196, 1f);
        int pink = argb(250, 190, 230, 1f);
        int base = Colors.lerp(green, pink, (float) wave);
        if (along > .58) base = Colors.lerp(base, argb(240, 248, 255, 1f), (float) ((along - .58) / .42 * .40));
        if (glowLayer) {
            int c = Colors.lerp(base, argb(250, 252, 255, 1f), (float) Math.min(1, rim * .7 + spec * 1.1));
            float a = (float) (.025 + rim * .10 + spec * .22) * (float) (.40 + .60 * front);
            a *= (float) Math.min(1, .35 + along * 2.5) * (1 + (float) hitPulse * .45f);
            return Colors.fade(c, Math.min(.50f, a));
        }
        int c = Colors.lerp(base, argb(250, 253, 255, 1f), (float) Math.min(1, rim * .90 + spec * .95 + .05));
        float a = (float) (.048 + .15 * rim + .42 * rim * rim + spec * (front * .72 + .14));
        a *= (float) (front * .62 + .38);
        a *= (float) Math.min(1, .55 + along * 1.8);
        a *= (float) (.74 + .26 * absFacing);
        a = Math.min(.86f, a + (float) hitPulse * .10f + (float) spec * .18f * (float) front);
        return Colors.fade(c, a);
    }

    // Lightning — faithful port of the Target-ESP-Lightning bolt geometry
    // (3 arcs, 4-times recursively jittered strokes with side branches).
    private static final int LIGHTNING_DEPTH = 4;
    private static final int LIGHTNING_BOLTS = 3;
    private static final int LIGHTNING_POINTS = 4;
    private static final double LIGHTNING_CELL_RATE = 6.0;
    private static final double LIGHTNING_PIXEL_SCALE = .0036;

    private static void lightning(Mesh glow, Vec3d feet, double height, double width, int first,
                                  double time, double hitPulse, float vis) {
        double hurt = Math.clamp(hitPulse, 0, 1);
        float flash = (float) (Math.sin(hurt * Math.PI) * .5);
        float baseAlpha = ((first >>> 24) & 255) / 255f;
        int base = Colors.lerp(Colors.withAlpha(first, 1f), 0xFFFF0000, flash);
        base = Colors.withAlpha(base, baseAlpha);
        double radius = (width * .75 + .16) * TARGET_ESP.radiusScale.get();
        int cell = (int) (time * LIGHTNING_CELL_RATE);
        float cellFrac = (float) (time * LIGHTNING_CELL_RATE - cell);

        for (int bolt = 0; bolt < LIGHTNING_BOLTS; bolt++) {
            float boltPhase = (float) (time * 1.3 + bolt / 3.0);
            int flashCell = (int) Math.floor(boltPhase);
            float flashFrac = boltPhase - flashCell;
            float fadeIn = Math.clamp(flashFrac / .08f, 0f, 1f);
            float fadeOut = 1f - Math.clamp((flashFrac - .42f) / .3f, 0f, 1f);
            float intensity = fadeIn * fadeOut * Math.clamp(.55f + .45f * lightningNoise(bolt, 900, cell * 4), 0f, 1f);
            if (intensity <= .01f) continue;

            float bob = (float) (height * .16 * Math.sin(time * 1.7 + bolt * 2.1));
            float baseAngle = lightningNoise(bolt, 11, flashCell) * (float) Math.PI;
            float arc = .6f + .5f * Math.abs(lightningNoise(bolt, 12, flashCell));
            float arcDir = lightningNoise(bolt, 13, flashCell) >= 0f ? 1f : -1f;
            float startY = (float) (height * (.85 + .05 * lightningNoise(bolt, 14, flashCell)));
            float drop = (float) (height * .67);
            float boltRadius = (float) (radius * (1 + .12 * lightningNoise(bolt, 15, flashCell)));
            float scroll = (float) (time * .9);

            double previousX = 0, previousY = 0, previousZ = 0;
            for (int point = 0; point < LIGHTNING_POINTS; point++) {
                float t = point / (float) (LIGHTNING_POINTS - 1);
                float angle = (float) (baseAngle + scroll + arcDir * arc * Math.PI * 2 * t);
                double pointX = Math.cos(angle) * boltRadius;
                double pointZ = Math.sin(angle) * boltRadius;
                double pointY = startY - drop * t + bob;
                if (point > 0) {
                    int seed = ((bolt * 131 + point) * 17 + flashCell * 101) | 1;
                    lightningStroke(glow, feet, previousX, previousY, previousZ, pointX, pointY, pointZ,
                            22f, .4f, seed, cell, cellFrac, intensity, vis, base);
                    lightningStroke(glow, feet, previousX, previousY, previousZ, pointX, pointY, pointZ,
                            10f, 1f, seed, cell, cellFrac, intensity, vis, base);
                    lightningStroke(glow, feet, previousX, previousY, previousZ, pointX, pointY, pointZ,
                            9f, 1f, seed, cell, cellFrac, intensity, vis, base);
                }
                previousX = pointX;
                previousY = pointY;
                previousZ = pointZ;
            }
        }
    }

    private static void lightningStroke(Mesh mesh, Vec3d feet,
                                        double x1, double y1, double z1, double x2, double y2, double z2,
                                        float pixelWidth, float alphaMultiplier, int seed, int cell, float cellFrac,
                                        float intensity, float vis, int color) {
        double lineWidth = pixelWidth * LIGHTNING_PIXEL_SCALE * intensity * Math.max(.12f, vis);
        float alpha = Math.min(1f, intensity * alphaMultiplier);
        if (lineWidth < .0006 || alpha <= .002f) return;
        int strokeColor = Colors.fade(color, alpha);
        lightningSubdivide(mesh, feet, x1, y1, z1, x2, y2, z2, LIGHTNING_DEPTH, lineWidth,
                strokeColor, strokeColor, seed, 0, cell, cellFrac);
    }

    private static void lightningSubdivide(Mesh mesh, Vec3d feet,
                                           double x1, double y1, double z1, double x2, double y2, double z2,
                                           int depth, double lineWidth, int from, int to,
                                           int seed, int level, int cell, float cellFrac) {
        double dx = x2 - x1, dy = y2 - y1, dz = z2 - z1;
        double length = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (depth <= 0 || length < 1.0e-4) {
            line(mesh, feet.add(x1, y1, z1), feet.add(x2, y2, z2), lineWidth, from, to);
            return;
        }
        double dirX = dx / length, dirY = dy / length, dirZ = dz / length;
        boolean vertical = Math.abs(dirY) >= .9;
        double u = vertical ? 1 : 0, v = vertical ? 0 : 1;
        double p1x = -dirZ * v, p1y = dirZ * u, p1z = dirX * v - dirY * u;
        double p1Length = Math.sqrt(p1x * p1x + p1y * p1y + p1z * p1z);
        if (p1Length < 1.0e-5) p1Length = 1;
        p1x /= p1Length;
        p1y /= p1Length;
        p1z /= p1Length;
        double p2x = dirY * p1z - dirZ * p1y;
        double p2y = dirZ * p1x - dirX * p1z;
        double p2z = dirX * p1y - dirY * p1x;

        float h1 = lightningSmoothNoise(seed, 0, cell, cellFrac);
        float h2 = lightningSmoothNoise(seed, 1, cell, cellFrac);
        double midScale = length * .3;
        double midX = (x1 + x2) * .5 + (p1x * h1 + p2x * h2) * midScale;
        double midY = (y1 + y2) * .5 + (p1y * h1 + p2y * h2) * midScale;
        double midZ = (z1 + z2) * .5 + (p1z * h1 + p2z * h2) * midScale;
        float midAlpha = (Colors.alpha(from) + Colors.alpha(to)) / 510f;
        int midColor = Colors.withAlpha(from, midAlpha);

        lightningSubdivide(mesh, feet, x1, y1, z1, midX, midY, midZ, depth - 1, lineWidth,
                from, midColor, seed * 2 + 7, level, cell, cellFrac);
        lightningSubdivide(mesh, feet, midX, midY, midZ, x2, y2, z2, depth - 1, lineWidth,
                midColor, to, seed * 2 + 9, level, cell, cellFrac);

        if (level < 2 && depth >= 2 && lightningSmoothNoise(seed, 2, cell, cellFrac) > .45f) {
            float b1 = lightningSmoothNoise(seed, 3, cell, cellFrac);
            float b2 = lightningSmoothNoise(seed, 4, cell, cellFrac);
            double bdx = dirX * .4 + p1x * b1 + p2x * b2;
            double bdy = dirY * .4 + p1y * b1 + p2y * b2;
            double bdz = dirZ * .4 + p1z * b1 + p2z * b2;
            double bLength = Math.sqrt(bdx * bdx + bdy * bdy + bdz * bdz);
            if (bLength < 1.0e-5) bLength = 1;
            double reach = length * .75;
            double endX = midX + bdx / bLength * reach;
            double endY = midY + bdy / bLength * reach;
            double endZ = midZ + bdz / bLength * reach;
            int branchFrom = Colors.withAlpha(from, midAlpha * .7f);
            int branchTo = Colors.withAlpha(from, 0f);
            lightningSubdivide(mesh, feet, midX, midY, midZ, endX, endY, endZ,
                    Math.min(depth - 1, 3), lineWidth * .55, branchFrom, branchTo,
                    seed * 3 + 13, level + 1, cell, cellFrac);
        }
    }

    private static float lightningNoise(int a, int b, int c) {
        int hash = a * 374761393 + b * 668265263 + c * 1274126177;
        hash = (hash ^ hash >>> 13) * 1274126177;
        hash ^= hash >>> 16;
        return (hash & 65535) / 32768.0f - 1.0f;
    }

    private static float lightningSmoothNoise(int a, int b, int cell, float t) {
        float from = lightningNoise(a, b, cell * 4);
        float to = lightningNoise(a, b, (cell + 1) * 4);
        float smooth = t * t * (3f - 2f * t);
        return from + (to - from) * smooth;
    }

    private static void shuriken(Mesh main, Mesh glow, Vec3d feet, double height, double width, double radius,
                                 int first, int second, Vec3d right, Vec3d up, double phase, double hitPulse) {
        double hurt = Math.min(1, hitPulse * 1.15);
        int mainColor = Colors.lerp(first, argb(255, 45, 45, 1f), (float) (hurt * .85));
        int accent = Colors.lerp(second, argb(255, 75, 75, 1f), (float) (hurt * .85));
        double scale = Math.max(.08, width * .95 * TARGET_ESP.radiusScale.get()) / .57;
        double orbit = width * .95 * TARGET_ESP.radiusScale.get()
                * (1 + .05 * Math.sin(phase * 1.15) - .15 * hitPulse);
        double centerY = feet.y + height * .5;
        double tipLen = .22 * scale, wingLen = .16 * scale;
        double lineWidth = Math.max(.010, radius * .030);
        for (int i = 0; i < 4; i++) {
            double angle = phase * 1.62 + i * TAU / 4;
            double cx = feet.x + Math.cos(angle) * orbit;
            double cy = centerY + Math.sin(phase * 2.08 + i) * .08 * scale;
            double cz = feet.z + Math.sin(angle) * orbit;
            Vec3d c = new Vec3d(cx, cy, cz);
            double dirAngle = angle + Math.PI;
            double dx = Math.cos(dirAngle), dz = Math.sin(dirAngle);
            Vec3d tip = c.add(dx * tipLen, 0, dz * tipLen);
            double wa1 = dirAngle + 2.4, wa2 = dirAngle - 2.4;
            Vec3d w1 = c.add(Math.cos(wa1) * wingLen, .10 * scale, Math.sin(wa1) * wingLen);
            Vec3d w2 = c.add(Math.cos(wa2) * wingLen, -.10 * scale, Math.sin(wa2) * wingLen);
            Vec3d notch = c.add(-dx * (tipLen * .4), 0, -dz * (tipLen * .4));
            int fill = Colors.fade(accent, .36f);
            int edge = Colors.fade(mainColor, .92f);
            int hint = lighten(mainColor, .55f);
            int glowEdge = Colors.fade(accent, .12f + .10f * (float) hitPulse);
            triangle(main, tip, w1, notch, fill, fill, fill);
            triangle(main, tip, notch, w2, fill, fill, fill);
            line(main, tip, w1, lineWidth * 1.15, edge);
            line(main, w1, notch, lineWidth * 1.15, edge);
            line(main, notch, w2, lineWidth * 1.15, edge);
            line(main, w2, tip, lineWidth * 1.15, edge);
            line(main, tip, w1, lineWidth * .42, hint);
            line(main, w1, notch, lineWidth * .42, hint);
            line(main, notch, w2, lineWidth * .42, hint);
            line(main, w2, tip, lineWidth * .42, hint);
            line(glow, tip, w1, lineWidth * 3.4, glowEdge);
            line(glow, w1, notch, lineWidth * 3.4, glowEdge);
            line(glow, notch, w2, lineWidth * 3.4, glowEdge);
            line(glow, w2, tip, lineWidth * 3.4, glowEdge);
            if (hitPulse > .04) {
                diamond(glow, tip, right, up, radius * .20 * hitPulse,
                        Colors.fade(lighten(accent, .5f), .30f * (float) hitPulse));
            }
        }
    }

    private static void triangle(Mesh mesh, Vec3d a, Vec3d b, Vec3d c, int ca, int cb, int cc) {
        mesh.quad(a, b, c, c, ca, cb, cc, cc);
    }

    // ---------------------------------------------------------------------
    // Shared primitives
    // ---------------------------------------------------------------------

    private static void hitRing(Mesh main, Mesh glow, Vec3d feet, double radius, int first, int second,
                                double phase, double hitPulse) {
        if (hitPulse <= .025) return;
        double expansion = 1 - hitPulse;
        float opacity = (float) (hitPulse * Math.min(1, expansion * 5));
        double r = radius * (1.03 + expansion * .85);
        double halfWidth = radius * .075 * (1 - expansion * .35);
        groundRing(main, feet.add(0, .052, 0), r, halfWidth, lighten(first, .65f), lighten(second, .65f),
                phase, opacity, false, 1.4f);
        groundRing(glow, feet.add(0, .053, 0), r, halfWidth * 1.6, lighten(first, .5f), lighten(second, .5f),
                phase, opacity * .35f, false, .8f);
    }

    private static void groundRing(Mesh mesh, Vec3d center, double radius, double halfWidth, int first, int second,
                                   double phase, float opacity, boolean dashed, float profilePower) {
        if (opacity <= .002f) return;
        int lanes = 4;
        for (int i = 0; i < SEGMENTS; i++) {
            double a = i * STEP, b = (i + 1) * STEP;
            double dashA = dashed ? dash(a, phase) : 1;
            double dashB = dashed ? dash(b, phase) : 1;
            if (dashed && dashA <= .001 && dashB <= .001) continue;
            int ca = tint(first, second, a - phase);
            int cb = tint(first, second, b - phase);
            Vec3d prevA = null, prevB = null;
            int prevCa = 0, prevCb = 0;
            for (int k = 0; k <= lanes; k++) {
                double u = -1 + 2.0 * k / lanes;
                double radial = u * halfWidth;
                double prof = Math.pow(Math.max(0, 1 - u * u), profilePower);
                int colorA = Colors.fade(ca, (float) (opacity * prof * dashA));
                int colorB = Colors.fade(cb, (float) (opacity * prof * dashB));
                Vec3d pa = center.add(Math.cos(a) * (radius + radial), 0, Math.sin(a) * (radius + radial));
                Vec3d pb = center.add(Math.cos(b) * (radius + radial), 0, Math.sin(b) * (radius + radial));
                if (k > 0) mesh.quad(prevA, pa, pb, prevB, prevCa, colorA, colorB, prevCb);
                prevA = pa;
                prevB = pb;
                prevCa = colorA;
                prevCb = colorB;
            }
        }
    }

    private static double dash(double angle, double phase) {
        double s = Math.sin(angle * 3 + phase * 1.6);
        return Math.clamp((s + .15) / .45, 0, 1);
    }

    private static void ribbon(Mesh mesh, Vec3d[] points, double[] halfWidths, boolean closed, int lanes,
                               Shade shade, Vec3d fallback) {
        int n = points.length;
        if (n < 2) return;
        Vec3d[] sides = new Vec3d[n];
        for (int i = 0; i < n; i++) {
            Vec3d prev = points[closed ? (i + n - 1) % n : Math.max(0, i - 1)];
            Vec3d next = points[closed ? (i + 1) % n : Math.min(n - 1, i + 1)];
            Vec3d tangent = next.subtract(prev);
            Vec3d view = points[i].lengthSquared() < 1e-9 ? new Vec3d(0, 0, 1) : points[i].normalize();
            Vec3d side = tangent.crossProduct(view);
            if (side.lengthSquared() < 1e-9) side = fallback;
            sides[i] = side.normalize();
        }
        int segments = closed ? n : n - 1;
        for (int s = 0; s < segments; s++) {
            int i = s, j = (s + 1) % n;
            Vec3d pi = points[i], pj = points[j];
            Vec3d si = sides[i], sj = sides[j];
            double wi = halfWidths[i], wj = halfWidths[j];
            if (wi <= 1e-5 && wj <= 1e-5) continue;
            double alongA = s / (double) segments;
            double alongB = (s + 1) / (double) segments;
            double signI = si.y >= 0 ? 1 : -1;
            double signJ = sj.y >= 0 ? 1 : -1;
            Vec3d prevPi = null, prevPj = null;
            int prevCi = 0, prevCj = 0;
            for (int k = 0; k <= lanes; k++) {
                double u = -1 + 2.0 * k / lanes;
                Vec3d piK = pi.add(si.multiply(u * wi));
                Vec3d pjK = pj.add(sj.multiply(u * wj));
                int ci = shade.color(alongA, u * signI);
                int cj = shade.color(alongB, u * signJ);
                if (k > 0) mesh.quad(prevPi, piK, pjK, prevPj, prevCi, ci, cj, prevCj);
                prevPi = piK;
                prevCi = ci;
                prevPj = pjK;
                prevCj = cj;
            }
        }
    }

    private static void glowStroke(Mesh main, Mesh glow, Vec3d from, Vec3d to, double width, int color) {
        line(glow, from, to, width * 3.6, Colors.fade(color, .07f));
        line(glow, from, to, width * 2.0, Colors.fade(lighten(color, .3f), .16f));
        line(main, from, to, width * 1.6, Colors.fade(lighten(color, .15f), .45f));
        line(main, from, to, width, lighten(color, .55f));
    }

    private static void line(Mesh mesh, Vec3d a, Vec3d b, double width, int color) {
        line(mesh, a, b, width, color, color);
    }

    private static void line(Mesh mesh, Vec3d a, Vec3d b, double width, int start, int end) {
        Vec3d tangent = b.subtract(a);
        if (tangent.lengthSquared() < 1e-10) return;
        Vec3d mid = a.add(b).multiply(.5);
        Vec3d view = mid.lengthSquared() < 1e-9 ? new Vec3d(0, 0, 1) : mid.normalize();
        Vec3d side = tangent.crossProduct(view);
        if (side.lengthSquared() < 1e-9) side = new Vec3d(1, 0, 0);
        side = side.normalize().multiply(width);
        mesh.quad(a.add(side), a.subtract(side), b.subtract(side), b.add(side), start, start, end, end);
    }

    private static void circle(Mesh mesh, Vec3d center, Vec3d right, Vec3d up, double radius, int color) {
        if (radius <= 1e-5) return;
        int segments = 16;
        Vec3d prev = center.add(right.multiply(radius));
        for (int i = 1; i <= segments; i++) {
            double a = i * TAU / segments;
            Vec3d next = center.add(right.multiply(Math.cos(a) * radius)).add(up.multiply(Math.sin(a) * radius));
            mesh.quad(center, prev, next, center, color, color, color, color);
            prev = next;
        }
    }

    private static void diamond(Mesh mesh, Vec3d center, Vec3d right, Vec3d up, double size, int color) {
        if (size <= 1e-5) return;
        Vec3d top = center.add(up.multiply(size));
        Vec3d bottom = center.subtract(up.multiply(size));
        Vec3d left = center.subtract(right.multiply(size * .72));
        Vec3d rightPoint = center.add(right.multiply(size * .72));
        mesh.quad(top, rightPoint, bottom, left, color, color, color, color);
    }

    private static int tint(int first, int second, double angle) {
        return Colors.lerp(first, second, (float) (.5 + .5 * Math.cos(angle)));
    }

    private static int lighten(int color, float amount) {
        return Colors.lerp(color, (color & 0xFF000000) | 0xFFFFFF, amount);
    }

    private static int argb(int r, int g, int b, float a) {
        int alpha = Math.round(Math.clamp(a, 0f, 1f) * 255f);
        return (alpha << 24) | ((r & 255) << 16) | ((g & 255) << 8) | (b & 255);
    }

    private static int ramp(int[] stops, double t) {
        t = Math.clamp(t, 0, 1);
        double f = t * (stops.length - 1);
        int i = (int) Math.floor(f);
        if (i >= stops.length - 1) return stops[stops.length - 1];
        return Colors.lerp(stops[i], stops[i + 1], (float) (f - i));
    }

    private static double[] scale(double[] values, double factor) {
        double[] result = new double[values.length];
        for (int i = 0; i < values.length; i++) result[i] = values[i] * factor;
        return result;
    }

    @FunctionalInterface
    private interface Shade {
        int color(double along, double across);
    }

    private static final class Mesh {
        private final Matrix4f matrix;
        private final float vis;
        private float[] positions = new float[2048 * 3];
        private int[] colors = new int[2048];
        private int count;

        private Mesh(Matrix4f matrix, float vis) {
            this.matrix = matrix;
            this.vis = vis;
        }

        void quad(Vec3d a, Vec3d b, Vec3d c, Vec3d d, int ca, int cb, int cc, int cd) {
            vertex(a, ca);
            vertex(b, cb);
            vertex(c, cc);
            vertex(d, cd);
        }

        void vertex(Vec3d p, int color) {
            if (count == colors.length) {
                int size = colors.length * 2;
                positions = java.util.Arrays.copyOf(positions, size * 3);
                colors = java.util.Arrays.copyOf(colors, size);
            }
            positions[count * 3] = (float) p.x;
            positions[count * 3 + 1] = (float) p.y;
            positions[count * 3 + 2] = (float) p.z;
            colors[count] = Colors.fade(color, vis);
            count++;
        }

        void flush(RenderLayer layer) {
            if (count == 0) return;
            var buffer = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
            for (int i = 0; i < count; i++) {
                buffer.vertex(matrix, positions[i * 3], positions[i * 3 + 1], positions[i * 3 + 2]).color(colors[i]);
            }
            var mesh = buffer.endNullable();
            if (mesh != null) layer.draw(mesh);
        }
    }
}
