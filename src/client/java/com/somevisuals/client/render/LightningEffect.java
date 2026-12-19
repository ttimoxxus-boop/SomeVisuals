package com.somevisuals.client.render;

import com.somevisuals.client.util.Colors;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.Vec3d;

import java.util.Random;

final class LightningEffect extends KillEffectInstance {
    static final double IMPACT = .09;
    private final Vec3d[] trunk = new Vec3d[19];
    private final Vec3d[][] branches = new Vec3d[3][5];
    private final Vec3d[] sparks = new Vec3d[16];

    LightningEffect(FrozenLivingSnapshot player, int tint, double size, long seed, double lifetime) {
        super(player, tint, size, seed, lifetime);
        var random = new Random(seed);
        trunk[0] = Vec3d.ZERO;
        for (int i = 1; i < trunk.length; i++) {
            trunk[i] = new Vec3d(random.nextDouble(-.64, .64) * size, i, random.nextDouble(-.64, .64) * size);
        }
        for (int i = 0; i < branches.length; i++) {
            Vec3d[] branch = branches[i];
            branch[0] = trunk[4 + i * 4];
            Vec3d direction = KillEffectMesh.radial(random.nextDouble(Math.TAU), size);
            for (int j = 1; j < branch.length; j++) {
                branch[j] = branch[0].add(direction.multiply(j * .58)).add(random.nextDouble(-.25, .25), -j * .58, random.nextDouble(-.25, .25));
            }
        }
        for (int i = 0; i < sparks.length; i++) {
            sparks[i] = KillEffectMesh.radial(i * Math.TAU / sparks.length, random.nextDouble(1.5, 4.2) * size)
                    .add(0, random.nextDouble(1.4, 3.7) * size, 0);
        }
    }

    @Override void render(MatrixStack matrices, VertexConsumerProvider.Immediate consumers, Vec3d camPos) {
        Vec3d origin = player.position.subtract(camPos).add(0, .025, 0);
        var mesh = new KillEffectMesh(matrices, consumers, KillEffectMesh.GLOW);
        double sinceImpact = age - IMPACT;
        float flash = sinceImpact < 0 ? .42f
                : (float) ((1 - KillEffectMesh.unit(sinceImpact / .33)) * (.68 + .32 * Math.cos(sinceImpact * 78)));
        if (flash > 0) {
            double front = (trunk.length - 1) * (1 - KillEffectMesh.unit(age / IMPACT));
            for (int i = trunk.length - 1; i > front; i--) {
                Vec3d top = origin.add(waver(trunk[i]));
                Vec3d bottom = origin.add(waver(trunk[i - 1]));
                stroke(mesh, top, top.lerp(bottom, Math.min(1, i - front)), size, flash);
            }
            for (int i = 0; i < branches.length; i++) {
                var branch = branches[i];
                double growth = KillEffectMesh.unit((age / IMPACT - (1 - branch[0].y / 18)) * 4) * (branch.length - 1);
                for (int j = 0; j < growth; j++) {
                    Vec3d from = origin.add(waver(branch[j]));
                    Vec3d to = origin.add(waver(branch[j + 1]));
                    stroke(mesh, from, from.lerp(to, Math.min(1, growth - j)), size * (.59 - j * .09), flash);
                }
            }
        }
        if (sinceImpact < 0) {
            consumers.draw(KillEffectMesh.GLOW);
            return;
        }
        double p = sinceImpact / (lifetime - IMPACT);
        mesh.ring(origin, (.08 + 3.1 * (1 - Math.pow(1 - p, 3))) * size, .19 * size, 0, Colors.fade(tint, (float) (1 - p)));
        float afterglow = (float) Math.exp(-sinceImpact * 14);
        mesh.ring(origin.add(0, .012, 0), (.06 + p * 1.15) * size, .40 * size, 0,
                Colors.fade(0xFFD8EFFF, afterglow * .78f));
        double echo = KillEffectMesh.unit((sinceImpact - .10) / (lifetime - IMPACT - .10));
        if (echo > 0) mesh.ring(origin.add(0, .027, 0), (.12 + 2.45 * (1 - Math.pow(1 - echo, 3))) * size,
                .06 * size, 0, Colors.fade(tint, (float) (.44 * Math.sin(echo * Math.PI) * (1 - echo))));
        for (var velocity : sparks) {
            Vec3d point = origin.add(velocity.multiply(sinceImpact)).add(0, -3.5 * sinceImpact * sinceImpact, 0);
            if (point.y < origin.y) continue;
            int color = Colors.fade(KillEffectMesh.rgb(tint, 0xF6FCFF), (float) (1 - p));
            mesh.shard(point, velocity.normalize().multiply(.17 * size * (1 - p)), .031 * size, color);
            Vec3d tail = point.subtract(velocity.add(0, -7 * sinceImpact, 0).normalize().multiply(.19 * size * (1 - p)));
            mesh.tube(tail, point, .012 * size, Colors.fade(color, 0), Colors.fade(color, .66f));
        }
        consumers.draw(KillEffectMesh.GLOW);
    }

    private Vec3d waver(Vec3d point) {
        double drift = size * .17 * Math.min(1, point.y);
        return point.add(Math.sin(age * 74 + point.y * 1.9) * drift, 0, Math.cos(age * 81 + point.y * 1.3) * drift);
    }

    private void stroke(KillEffectMesh mesh, Vec3d a, Vec3d b, double scale, float flash) {
        int outer = Colors.fade(tint, .27f * flash), core = Colors.fade(0xFFF4FCFF, flash);
        mesh.tube(a, b, .125 * scale, outer, outer);
        mesh.tube(a, b, .035 * scale, core, core);
    }
}
