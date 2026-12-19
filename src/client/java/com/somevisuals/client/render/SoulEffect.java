package com.somevisuals.client.render;

import com.somevisuals.client.util.Colors;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.Vec3d;

final class SoulEffect extends KillEffectInstance {
    SoulEffect(FrozenLivingSnapshot player, int tint, double size, long seed) {
        super(player, tint, size, seed, 2.6);
    }

    @Override void render(MatrixStack matrices, VertexConsumerProvider.Immediate consumers, Vec3d camPos) {
        double progress = age / lifetime;
        double fade = 1 - progress;
        Vec3d foot = player.position.subtract(camPos).add(0, 4 * progress, 0);
        int soul = Colors.lerp(0xD9D5FAFF, KillEffectMesh.rgb(0xD9000000, tint & 0xFFFFFF), .33f);
        player.render(matrices, consumers, foot, (float) (Math.sin(progress * Math.TAU * 1.65) * 4),
                Colors.fade(soul, (float) fade), 0, 0);
        for (int ribbon = 0; ribbon < 2; ribbon++) {
            var mesh = new KillEffectMesh(matrices, consumers, KillEffectMesh.RIBBON);
            for (int i = 0; i <= 56; i++) {
                double u = i / 56.0;
                double angle = age * 6.1 + ribbon * Math.PI - u * Math.TAU * 1.8;
                double radius = (Math.max(.48, player.width * .65) + Math.sin(u * Math.PI) * .16) * size;
                Vec3d center = foot.add(KillEffectMesh.radial(angle, radius)).add(0, player.height * .92 - u * (player.height + .25), 0);
                float opacity = (float) (fade * Math.sin(u * Math.PI) * (.98 - u * .45));
                mesh.vertex(center.add(0, .07 * size, 0), Colors.fade(0xD9EDFFFF, opacity));
                mesh.vertex(center.add(KillEffectMesh.radial(angle, .14 * size)).add(0, -.03, 0), Colors.fade(soul, opacity * .2f));
            }
            consumers.draw(KillEffectMesh.RIBBON);
        }
        var mesh = new KillEffectMesh(matrices, consumers, KillEffectMesh.GLOW);
        double phase = (seed & 255) / 41.0;
        for (int i = 0; i < 28; i++) {
            double p = (age * (.52 + i % 4 * .09) + i * .129) % 1;
            Vec3d point = foot.add(KillEffectMesh.radial(phase + i * 2.399963 + p * 2.5, (.36 + i % 7 * .09) * size))
                    .add(0, -.7 + 2.8 * p, 0);
            int spark = Colors.fade(soul, (float) (fade * Math.sin(Math.PI * p)));
            mesh.shard(point, new Vec3d(0, .08 * size, 0), .025 * size, spark);
        }
        consumers.draw(KillEffectMesh.GLOW);
    }
}
