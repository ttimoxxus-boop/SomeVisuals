package com.somevisuals.client.render;

import com.somevisuals.client.util.Colors;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.Vec3d;

import java.util.Random;

final class ShatterEffect extends KillEffectInstance {
    private static final double HOLD = .2;
    private static final int[][] FACES = {{0, 1, 3, 2}, {4, 6, 7, 5}, {0, 4, 5, 1}, {2, 3, 7, 6}, {0, 2, 6, 4}, {1, 5, 7, 3}};
    private final Piece[] pieces = new Piece[32];

    ShatterEffect(FrozenLivingSnapshot player, int tint, double size, long seed, double lifetime) {
        super(player, tint, size, seed, lifetime);
        var random = new Random(seed);
        for (int i = 0; i < pieces.length; i++) {
            double x = random.nextDouble(-.5, .5) * player.width;
            double y = (i + random.nextDouble()) / pieces.length * player.height;
            double z = random.nextDouble(-.5, .5) * player.width;
            Vec3d velocity = KillEffectMesh.radial(random.nextDouble(Math.TAU), random.nextDouble(.55, 2.7) * size)
                    .add(0, random.nextDouble(.75, 2.9) * size, 0);
            pieces[i] = new Piece(new Vec3d(x, y, z), velocity, random.nextDouble(.044, .102) * size,
                    random.nextDouble(-8, 8), random.nextDouble(-8, 8), random.nextDouble(Math.TAU));
        }
    }

    @Override void render(MatrixStack matrices, VertexConsumerProvider.Immediate consumers, Vec3d camPos) {
        Vec3d origin = player.position.subtract(camPos);
        double flight = Math.max(0, age - HOLD);
        double remaining = 1 - flight / (lifetime - HOLD);
        double appear = Math.min(1, age * 40);
        var mesh = new KillEffectMesh(matrices, consumers, KillEffectMesh.SOLID);
        int edge = Colors.fade(Colors.lerp(tint, 0xFFF0F8FF, .38f), (float) (appear * remaining));
        for (var piece : pieces) {
            Vec3d center = origin.add(piece.position).add(piece.velocity.multiply(flight));
            double ground = origin.y + piece.radius * remaining;
            center = new Vec3d(center.x, Math.max(ground, center.y - 3.7 * flight * flight), center.z);
            double radius = Math.max(.0001, piece.radius * remaining * appear);
            Vec3d[] corner = new Vec3d[8];
            for (int i = 0; i < 8; i++) {
                corner[i] = new Vec3d((i & 1) == 0 ? -radius : radius, (i & 2) == 0 ? -radius : radius, (i & 4) == 0 ? -radius : radius)
                        .rotateX((float) (age * piece.pitch + piece.phase)).rotateY((float) (age * piece.yaw)).add(center);
            }
            for (int face = 0; face < FACES.length; face++) {
                int[] f = FACES[face];
                int color = Colors.fade(tint, (float) (appear * remaining * (.32 + face * .09)));
                mesh.quad(corner[f[0]], corner[f[1]], corner[f[2]], corner[f[3]], color, color);
            }
            for (int i = 0; i < 8; i++) for (int bit = 1; bit <= 4; bit <<= 1) {
                if ((i & bit) == 0) mesh.tube(corner[i], corner[i | bit], radius * .09, edge, edge);
            }
        }
        consumers.draw(KillEffectMesh.SOLID);
        if (flight > 0) {
            var glow = new KillEffectMesh(matrices, consumers, KillEffectMesh.GLOW);
            for (int i = 0; i < pieces.length; i += 2) {
                var piece = pieces[i];
                Vec3d point = origin.add(piece.position).add(piece.velocity.multiply(flight * 1.18)).add(0, -4 * flight * flight, 0);
                if (point.y <= origin.y) continue;
                glow.shard(point, piece.velocity.normalize().multiply(.095 * size * remaining), .024 * size * remaining,
                        Colors.fade(edge, (float) Math.min(1, flight * 16)));
            }
            consumers.draw(KillEffectMesh.GLOW);
        }
    }

    private record Piece(Vec3d position, Vec3d velocity, double radius, double pitch, double yaw, double phase) {}
}
