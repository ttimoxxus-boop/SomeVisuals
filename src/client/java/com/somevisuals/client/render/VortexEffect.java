package com.somevisuals.client.render;

import com.somevisuals.client.util.Colors;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.Vec3d;

import java.util.Random;

final class VortexEffect extends KillEffectInstance {
    static final double COLLAPSE = .45;
    private final Vec3d[] particles = new Vec3d[20];

    VortexEffect(FrozenLivingSnapshot player, int tint, double size, long seed, double lifetime) {
        super(player, tint, size, seed, lifetime);
        var random = new Random(seed);
        for (int i = 0; i < particles.length; i++) {
            particles[i] = KillEffectMesh.radial(i * 2.399963, random.nextDouble(.65, 1.65) * size)
                    .add(0, random.nextDouble(-.72, .72) * size, 0);
        }
    }

    @Override void render(MatrixStack matrices, VertexConsumerProvider.Immediate consumers, Vec3d camPos) {
        Vec3d center = player.position.subtract(camPos).add(0, player.height * .55, 0);
        if (age < COLLAPSE) {
            double p = age / COLLAPSE;
            double radius = size * (.23 + .047 * Math.sin(age * 48)) * Math.min(1, age * 34) * Math.min(1, (1 - p) * 9);
            var dark = new KillEffectMesh(matrices, consumers, KillEffectMesh.SOLID);
            dark.sphere(center, radius, 0xF5171025, false, age * 26);
            consumers.draw(KillEffectMesh.SOLID);
            var glow = new KillEffectMesh(matrices, consumers, KillEffectMesh.GLOW);
            for (int i = 0; i < 42; i++) {
                double a = i * Math.TAU / 42 + age * 17, b = a + Math.TAU / 42;
                Vec3d u = KillEffectMesh.radial(a, radius * 1.12).rotateX(.48f), v = KillEffectMesh.radial(b, radius * 1.12).rotateX(.48f);
                int color = Colors.fade(tint, (float) (.27 + .65 * Math.pow(Math.sin(i * Math.TAU / 42 - age * 12), 2)));
                glow.quad(center.add(u), center.add(v), center.add(v.multiply(1.82)), center.add(u.multiply(1.82)), color, tint & 0xFFFFFF);
            }
            for (var initial : particles) {
                var offset = initial.rotateY((float) (p * 6)).multiply(1 - p * p);
                glow.shard(center.add(offset), offset.normalize().multiply(.10 * size), .039 * size, Colors.fade(tint, (float) Math.min(1, age * 20)));
            }
            consumers.draw(KillEffectMesh.GLOW);
        } else {
            double elapsed = age - COLLAPSE, p = elapsed / (lifetime - COLLAPSE);
            double radius = size * (p == 0 ? 0 : 3.35 * (1 - Math.pow(2, -10 * p)));
            var glow = new KillEffectMesh(matrices, consumers, KillEffectMesh.GLOW);
            glow.sphere(center, Math.max(.02, radius), Colors.fade(tint, (float) (.47 * (1 - p) * (1 - p))), true, 0);
            for (var initial : particles) {
                var direction = initial.normalize();
                Vec3d point = center.add(direction.multiply(radius * (.65 + initial.length() / size * .25))).add(0, -elapsed * elapsed, 0);
                glow.shard(point, direction.multiply(.22 * size * (1 - p)), .055 * size * (1 - p), Colors.fade(tint, (float) (1 - p)));
            }
            consumers.draw(KillEffectMesh.GLOW);
        }
    }
}
