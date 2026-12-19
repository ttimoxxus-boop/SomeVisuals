package com.somevisuals.client.render;

import com.somevisuals.client.util.Colors;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import static com.somevisuals.client.module.ModuleManager.*;

record WorldDecor(VertexConsumer out, Matrix4f matrix, Vec3d camera, Vec3d right, Vec3d up) {
    static Vec3d axis(Vector3f axis) { return new Vec3d(axis.x, axis.y, axis.z); }

    void quad(Vec3d a, Vec3d b, Vec3d c, Vec3d d, int color) {
        vertex(a, color);
        vertex(b, color);
        vertex(c, color);
        vertex(d, color);
    }

    void line(Vec3d a, Vec3d b, double width, int color) {
        line(a, b, width, color, color);
    }

    void line(Vec3d a, Vec3d b, double width, int start, int end) {
        Vec3d side = b.subtract(a).crossProduct(a).normalize().multiply(width);
        vertex(a.add(side), start);
        vertex(a.subtract(side), start);
        vertex(b.subtract(side), end);
        vertex(b.add(side), end);
    }

    void vertex(Vec3d point, int color) {
        out.vertex(matrix, (float) point.x, (float) point.y, (float) point.z).color(color);
    }

    void particle(Vec3d center, double size, String shape, int color) {
        Vec3d r = right.multiply(size), u = up.multiply(size);
        switch (shape) {
            case "Квадрат" -> quad(center.add(r).add(u), center.subtract(r).add(u), center.subtract(r).subtract(u), center.add(r).subtract(u), color);
            case "Ромб", "Искра" -> {
                if (shape.equals("Искра")) u = u.multiply(2.5);
                quad(center.add(r), center.add(u), center.subtract(r), center.subtract(u), color);
            }
            case "Снежинка" -> {
                for (int i = 0; i < 6; i++) {
                    Vec3d tip = radial(r, u, i * Math.PI / 3, 1);
                    line(center, center.add(tip), size * .09, color);
                }
            }
            default -> {
                boolean star = shape.equals("Звезда"), bubble = shape.equals("Пузырь");
                int segments = star ? 10 : 12;
                for (int i = 0; i < segments; i++) {
                    double a = i * 2 * Math.PI / segments, b = (i + 1) * 2 * Math.PI / segments;
                    Vec3d first = radial(r, u, a, star && i % 2 != 0 ? .43 : 1);
                    Vec3d second = radial(r, u, b, star && i % 2 == 0 ? .43 : 1);
                    if (bubble) quad(center.add(first), center.add(second), center.add(second.multiply(.75)), center.add(first.multiply(.75)), color);
                    else {
                        vertex(center, color);
                        vertex(center.add(first), star ? color : Colors.fade(color, 0));
                        vertex(center.add(second), star ? color : Colors.fade(color, 0));
                        vertex(center, color);
                    }
                }
            }
        }
    }

    private static Vec3d radial(Vec3d right, Vec3d up, double angle, double radius) {
        return right.multiply(Math.cos(angle) * radius).add(up.multiply(Math.sin(angle) * radius));
    }

    void draw(MinecraftClient client, float delta, long now) {
        var player = client.player;
        if (HAT.active() && !client.options.getPerspective().isFirstPerson() && !player.isInvisible() && !player.isSleeping()) {
            var center = player.getLerpedPos(delta).subtract(camera).add(0, player.getHeight() + 0.07, 0);
            var tip = center.add(0, HAT.height.get(), 0);
            double radius = HAT.radius.get();
            Vec3d old = center.add(radius, 0, 0);
            for (int i = 1; i <= 64; i++) {
                double angle = i * Math.PI / 32;
                var next = center.add(radius * Math.cos(angle), 0, radius * Math.sin(angle));
                int color = HAT.tint.get();
                if (HAT.rainbow.get()) color = (color & 0xff000000) | (java.awt.Color.HSBtoRGB(i / 64f + (now % 6000000000L) / 6e9f, .78f, 1) & 0xffffff);
                vertex(tip, Colors.fade(color, 0.45f));
                vertex(old, color);
                vertex(next, color);
                vertex(tip, Colors.fade(color, 0.45f));
                line(old, next, 0.006, color);
                old = next;
            }
        }
        if (!BOXES.active()) return;
        int remaining = 96;
        for (var e : VisualCulling.nearby(client.world, player, 32)) {
            if (e == player || e.isInvisible() || !e.isAlive() || e.isSpectator() || e.squaredDistanceTo(player) > 1024) continue;
            boolean match = switch (BOXES.filter.get()) {
                case "Мобы" -> e instanceof LivingEntity && !(e instanceof PlayerEntity);
                case "Игроки" -> e instanceof PlayerEntity;
                case "Предметы" -> e instanceof ItemEntity;
                default -> true;
            };
            if (!match || VisualCulling.outside(e.getBoundingBox().expand(3)) || !player.canSee(e)) continue;
            var pos = e.getLerpedPos(delta).subtract(camera);
            var box = e.getBoundingBox().offset(pos.subtract(e.getEntityPos()));
            double width = Math.max(1, box.getCenter().length()) * BOXES.width.get() * 0.00085;
            Vec3d[] corner = new Vec3d[8];
            for (int i = 0; i < 8; i++) corner[i] = new Vec3d((i & 1) == 0 ? box.minX : box.maxX,
                    (i & 2) == 0 ? box.minY : box.maxY, (i & 4) == 0 ? box.minZ : box.maxZ);
            int color = BOXES.tint.get();
            if (BOXES.fill.get()) {
                int fill = Colors.fade(color, .12f);
                for (int bit = 1; bit <= 4; bit *= 2) {
                    int a = bit == 1 ? 2 : 1, b = 7 ^ bit ^ a;
                    for (int i = 0; i <= bit; i += bit) quad(corner[i], corner[i|a], corner[i|a|b], corner[i|b], fill);
                }
            }
            for (int bit = 1; bit <= 4; bit *= 2) {
                for (int i = 0; i < 8; i++) if ((i & bit) == 0) line(corner[i], corner[i | bit], width, color);
            }
            if (BOXES.look.get() && e instanceof LivingEntity) {
                var eye = pos.add(0, e.getStandingEyeHeight(), 0);
                line(eye, eye.add(e.getRotationVec(delta).multiply(1.5)), width, color);
            }
            if (--remaining == 0) break;
        }
    }
}
