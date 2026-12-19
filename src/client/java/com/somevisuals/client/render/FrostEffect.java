package com.somevisuals.client.render;

import com.somevisuals.client.util.Colors;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.Vec3d;

import java.util.Random;

final class FrostEffect extends KillEffectInstance {
    private final Crystal[] crystals = new Crystal[8];

    FrostEffect(FrozenLivingSnapshot player, int tint, double size, long seed, double lifetime) {
        super(player, tint, size, seed, lifetime);
        var random = new Random(seed);
        double footprint = Math.max(0, (player.width - .6) * .5);
        for (int i = 0; i < crystals.length; i++) {
            double angle = i * Math.TAU / crystals.length + random.nextDouble(-.19, .19);
            crystals[i] = new Crystal(angle, footprint + random.nextDouble(.41, .84) * size, random.nextDouble(.12, .24) * size,
                    random.nextDouble(.54, 1.74) * size, random.nextDouble(.12, .47) * size);
        }
    }

    @Override void render(MatrixStack matrices, VertexConsumerProvider.Immediate consumers, Vec3d camPos) {
        Vec3d foot = player.position.subtract(camPos);
        float fade = (float) KillEffectMesh.unit((lifetime - age) / .46);
        float freeze = (float) KillEffectMesh.unit(age / .36);
        int skin = Colors.lerp(0xFFFFFFFF, 0xCC99D9FF, freeze);
        player.render(matrices, consumers, foot, 0, Colors.fade(skin, fade), Colors.fade(0xFFE7F9FF, fade), freeze);
        var mesh = new KillEffectMesh(matrices, consumers, KillEffectMesh.SOLID);
        int base = Colors.fade(Colors.lerp(0xCCC4F2FF, KillEffectMesh.rgb(0xCC000000, tint & 0xFFFFFF), .24f), fade);
        int tip = Colors.fade(0x26FFFFFF, fade);
        for (int i = 0; i < crystals.length; i++) {
            Crystal crystal = crystals[i];
            double time = KillEffectMesh.unit((age - i * .003) / (.15 - i * .003));
            if (time == 0) continue;
            double q = time - 1;
            double rise = 1 + 2.70158 * q * q * q + 1.70158 * q * q;
            Vec3d origin = foot.add(KillEffectMesh.radial(crystal.angle, crystal.distance)).add(0, .012, 0);
            Vec3d peak = origin.add(KillEffectMesh.radial(crystal.angle + .22, crystal.lean * time)).add(0, crystal.height * rise, 0);
            for (int side = 0; side < 6; side++) {
                double angle = crystal.angle + side * Math.PI / 3;
                Vec3d a = origin.add(KillEffectMesh.radial(angle, crystal.width));
                Vec3d b = origin.add(KillEffectMesh.radial(angle + Math.PI / 3, crystal.width));
                int shade = Colors.fade(base, .64f + .18f * (side % 3));
                mesh.triangle(a, b, peak, shade, shade, tip);
                mesh.tube(a, peak, .006 * size, Colors.fade(0xBDEFFFFF, fade), tip);
            }
        }
        consumers.draw(KillEffectMesh.SOLID);
        mesh = new KillEffectMesh(matrices, consumers, KillEffectMesh.GLOW);
        if (freeze < 1) {
            mesh.ring(foot.add(0, freeze * player.height, 0), Math.max(.43, player.width * .66) * size, .19 * size, 0,
                    Colors.fade(0xD9BFF7FF, (float) Math.sin(Math.PI * freeze)));
        }
        for (int i = 0; i < 20; i++) {
            double drift = (age * (.46 + i % 4 * .08) + i * .137) % 1;
            double angle = i * 2.399963 + age * .48;
            Vec3d point = foot.add(KillEffectMesh.radial(angle, (player.width * .5 + .32 + i % 3 * .15) * size))
                    .add(0, drift * (player.height + .35), 0);
            int sparkle = Colors.fade(0xFFC9F4FF, (float) (Math.sin(drift * Math.PI) * fade * freeze * .75));
            mesh.shard(point, new Vec3d(0, .046 * size, 0), .017 * size, sparkle);
        }
        consumers.draw(KillEffectMesh.GLOW);
    }

    private record Crystal(double angle, double distance, double width, double height, double lean) {}
}
