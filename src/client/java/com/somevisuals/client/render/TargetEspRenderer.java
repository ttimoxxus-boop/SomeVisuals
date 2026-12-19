package com.somevisuals.client.render;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.somevisuals.client.module.visual.Visuals.TargetEsp.Mode;
import com.somevisuals.client.util.Colors;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.math.Vec3d;

import static com.somevisuals.client.module.ModuleManager.TARGET_ESP;

final class TargetEspRenderer {
    private static final int SEGMENTS = 96;
    private static final double STEP = 2 * Math.PI / SEGMENTS;
    private static final Vec3d X = new Vec3d(1, 0, 0), Z = new Vec3d(0, 0, 1);
    private static final RenderLayer LAYER = WorldEffects.layer("target_esp", BlendFunction.TRANSLUCENT);
    private static LivingEntity target;
    private static long lastHitNs, lastFrameNs;
    private static float alpha;
    private static double phase;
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
        phase = (phase + dt * 2.4 * TARGET_ESP.speed.get()) % (2 * Math.PI);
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
        double radius = Math.max(.18, target.getWidth() * .85) * TARGET_ESP.radiusScale.get() * (.88 + .12 * vis + .09 * hitPulse);
        int first = Colors.fade(TARGET_ESP.color1.get(), vis);
        int second = Colors.fade(TARGET_ESP.color2.get(), vis);
        var buffer = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        var rotation = context.worldState().cameraRenderState.orientation;
        var batch = new WorldDecor(buffer, context.matrices().peek().getPositionMatrix(), camera,
                WorldDecor.axis(new org.joml.Vector3f(1, 0, 0).rotate(rotation)),
                WorldDecor.axis(new org.joml.Vector3f(0, 1, 0).rotate(rotation)));
        switch (Mode.valueOf(TARGET_ESP.mode.get())) {
            case Ring -> ring(batch, feet, radius, phase, first, second);
            case Wave -> wave(batch, feet, target.getHeight(), radius, phase, first, second);
            case Ghost -> ghost(batch, feet, target.getHeight(), radius, first, second);
            case Cube -> brackets(batch, feet.add(0, target.getHeight() * .54, 0), Math.max(radius, target.getHeight() * .42), first, second);
            case Crystals -> crystals(batch, feet, target.getHeight(), radius, first, second);
        }
        if (hitPulse > .025) {
            double expansion = 1 - hitPulse;
            float opacity = (float) (hitPulse * Math.min(1, expansion * 5));
            ribbon(batch, feet.add(0, .051, 0), X, Z, radius * (1.03 + expansion * .80), radius * .07,
                    phase, Colors.fade(highlight(first, .65f), opacity), Colors.fade(second, opacity * .68f));
        }
        var mesh = buffer.endNullable();
        if (mesh != null) LAYER.draw(mesh);
    }

    private static void brackets(WorldDecor batch, Vec3d center, double r, int first, int second) {
        double angle = .24 * Math.sin(phase);
        Vec3d x = batch.right().multiply(Math.cos(angle)).add(batch.up().multiply(Math.sin(angle)));
        Vec3d y = batch.up().multiply(Math.cos(angle)).subtract(batch.right().multiply(Math.sin(angle)));
        for (int i = 0; i < 4; i++) {
            double sx = (i & 1) == 0 ? r : -r, sy = (i & 2) == 0 ? r : -r;
            Vec3d corner = center.add(x.multiply(sx)).add(y.multiply(sy));
            Vec3d a = corner.subtract(x.multiply(sx * .48)), b = corner.subtract(y.multiply(sy * .48));
            Vec3d bendStart = corner.subtract(x.multiply(sx * .13)), bendEnd = corner.subtract(y.multiply(sy * .13));
            int color = tint(first, second, phase + i * Math.PI / 2);
            glowStroke(batch, a, bendStart, .035 * r, color);
            Vec3d previous = bendStart;
            for (int step = 1; step <= 5; step++) {
                double t = step / 5.0;
                Vec3d next = bendStart.lerp(corner, t).lerp(corner.lerp(bendEnd, t), t);
                glowStroke(batch, previous, next, .035 * r, color);
                previous = next;
            }
            glowStroke(batch, bendEnd, b, .035 * r, color);
            batch.particle(a, .064 * r, "Светлячок", Colors.fade(color, .6f));
            batch.particle(b, .064 * r, "Светлячок", Colors.fade(color, .6f));
        }
    }

    private static void glowStroke(WorldDecor batch, Vec3d from, Vec3d to, double width, int color) {
        batch.line(from, to, width * 3.4, Colors.fade(color, .07f));
        batch.line(from, to, width * 1.8, Colors.fade(color, .20f));
        batch.line(from, to, width, highlight(color, .42f));
    }

    private static Vec3d orbitPoint(Vec3d feet, double height, double radius, double angle, int index) {
        return feet.add(Math.cos(angle) * radius, height * (.53 + .40 * Math.sin(angle * 2 + index)), Math.sin(angle) * radius);
    }

    private static void ghost(WorldDecor batch, Vec3d feet, double height, double radius, int first, int second) {
        for (int i = 0; i < 3; i++) {
            double angle = phase + i * Math.TAU / 3;
            double orbit = radius * 1.64;
            double size = radius * (.22 + .06 * i);
            int color = tint(first, second, angle);
            for (int step = 18; step >= 1; step--) {
                float fade = 1 - step / 19f;
                Vec3d point = orbitPoint(feet, height, orbit, angle - step * .055, i);
                batch.particle(point, size * (.35 + fade * .78), "Светлячок", Colors.fade(color, fade * fade * .46f));
            }
            Vec3d head = orbitPoint(feet, height, orbit, angle, i);
            double flicker = .93 + .07 * Math.sin(phase * 7 + i * 2.4);
            batch.particle(head, size * 2.6 * flicker, "Светлячок", Colors.fade(color, .48f));
            batch.particle(head, size * 1.25, "Светлячок", highlight(color, .50f));
            batch.particle(head, size * .72 * flicker, "Светлячок", highlight(color, .92f));
        }
    }

    private static void crystals(WorldDecor batch, Vec3d feet, double height, double radius, int first, int second) {
        int count = 8;
        for (int i = 0; i < count; i++) {
            double a = phase + i * Math.TAU / count;
            Vec3d center = orbitPoint(feet, height, radius * (1.45 + .22 * (i % 3)), a, i);
            double size = radius * (.11 + (i % 3) * .056);
            int color = tint(first, second, a);
            batch.particle(center, size * 2.1, "Светлячок", Colors.fade(color, .33f));
            Vec3d axis = new Vec3d(Math.cos(a) * .48, 1, Math.sin(a) * .48).normalize();
            Vec3d top = center.add(axis.multiply(size * 1.65)), bottom = center.subtract(axis.multiply(size * 1.65));
            Vec3d uAxis = axis.crossProduct(X).normalize(), vAxis = axis.crossProduct(uAxis);
            for (int face = 0; face < 4; face++) {
                double u = a * 2 + face * Math.PI / 2, v = u + Math.PI / 2;
                Vec3d p = center.add(uAxis.multiply(Math.cos(u) * size)).add(vAxis.multiply(Math.sin(u) * size));
                Vec3d q = center.add(uAxis.multiply(Math.cos(v) * size)).add(vAxis.multiply(Math.sin(v) * size));
                int facet = highlight(color, (float) (.18 + .30 * (.5 + .5 * Math.sin(u))));
                quad(batch, top, p, q, q, highlight(color, .78f), facet, facet, facet);
                quad(batch, bottom, q, p, p, Colors.fade(color, .52f), facet, facet, facet);
            }
        }
    }

    private static void ring(WorldDecor batch, Vec3d feet, double radius, double phase, int first, int second) {
        Vec3d center = feet.add(0, .04, 0);
        double r = radius * (1 + .055 * Math.sin(phase));
        ribbon(batch, center, X, Z, r, r * .24, phase, Colors.fade(first, .21f), Colors.fade(second, .21f));
        ribbon(batch, center, X, Z, r, r * .12, phase, first, second);
        ribbon(batch, center.add(0, .003, 0), X, Z, r, r * .036, phase, highlight(first, .57f), highlight(second, .57f));
        ribbon(batch, center.add(0, .011, 0), X, Z, r * 1.17, r * .028, -phase, Colors.fade(first, .33f), Colors.fade(second, .33f));
    }

    private static void wave(WorldDecor batch, Vec3d feet, double height, double radius, double phase, int first, int second) {
        double travel = Math.max(.02, height - .04);
        double y = .04 + travel * (.5 + .5 * Math.sin(phase));
        double tail = Math.clamp(y - Math.cos(phase) * travel * .31, .04, .04 + travel);
        for (int i = 0; i < SEGMENTS; i++) {
            double a = i * STEP, b = (i + 1) * STEP;
            int ca = tint(first, second, a - phase), cb = tint(first, second, b - phase);
            quad(batch, feet.add(Math.cos(a) * radius, y, Math.sin(a) * radius),
                    feet.add(Math.cos(b) * radius, y, Math.sin(b) * radius),
                    feet.add(Math.cos(b) * radius, tail, Math.sin(b) * radius),
                    feet.add(Math.cos(a) * radius, tail, Math.sin(a) * radius),
                    Colors.fade(ca, .6f), Colors.fade(cb, .6f), Colors.fade(cb, 0), Colors.fade(ca, 0));
        }
        Vec3d crest = feet.add(0, y, 0);
        ribbon(batch, crest, X, Z, radius, radius * .17, phase, Colors.fade(first, .32f), Colors.fade(second, .32f));
        ribbon(batch, crest.add(0, .003, 0), X, Z, radius, radius * .053, phase, highlight(first, .53f), highlight(second, .53f));
    }

    private static void ribbon(WorldDecor batch, Vec3d center, Vec3d u, Vec3d v, double radius,
                               double width, double phase, int first, int second) {
        for (int i = 0; i < SEGMENTS; i++) {
            double a = i * STEP, b = (i + 1) * STEP;
            Vec3d left = u.multiply(Math.cos(a)).add(v.multiply(Math.sin(a)));
            Vec3d right = u.multiply(Math.cos(b)).add(v.multiply(Math.sin(b)));
            int ca = tint(first, second, a - phase), cb = tint(first, second, b - phase);
            Vec3d pa = center.add(left.multiply(radius)), pb = center.add(right.multiply(radius));
            quad(batch, pa, pb, pb.add(right.multiply(width)), pa.add(left.multiply(width)),
                    ca, cb, Colors.fade(cb, 0), Colors.fade(ca, 0));
            quad(batch, pa.subtract(left.multiply(width)), pb.subtract(right.multiply(width)), pb, pa,
                    Colors.fade(ca, 0), Colors.fade(cb, 0), cb, ca);
        }
    }

    private static int tint(int first, int second, double angle) {
        return Colors.lerp(first, second, (float) (.5 + .5 * Math.cos(angle)));
    }

    private static int highlight(int color, float amount) {
        return Colors.lerp(color, color | 0xFFFFFF, amount);
    }

    private static void quad(WorldDecor batch, Vec3d a, Vec3d b, Vec3d c, Vec3d d, int ca, int cb, int cc, int cd) {
        batch.vertex(a, ca);
        batch.vertex(b, cb);
        batch.vertex(c, cc);
        batch.vertex(d, cd);
    }
}
