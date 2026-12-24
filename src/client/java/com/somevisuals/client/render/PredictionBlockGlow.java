package com.somevisuals.client.render;

import com.somevisuals.client.util.Colors;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

final class PredictionBlockGlow {
    private static final int[][] EDGES = {
            {0, 1}, {2, 3}, {4, 5}, {6, 7},
            {0, 2}, {1, 3}, {4, 6}, {5, 7},
            {0, 4}, {1, 5}, {2, 6}, {3, 7}
    };
    private static final int[][] FACES = {
            {0, 1, 5, 4}, {2, 3, 7, 6},
            {0, 1, 3, 2}, {4, 5, 7, 6},
            {0, 2, 6, 4}, {1, 3, 7, 5}
    };

    private PredictionBlockGlow() {}

    static void base(WorldDecor batch, BlockPos block, int color, double width) {
        Vec3d[] corners = corners(batch.camera(), block, .003);
        for (int[] edge : EDGES) batch.line(corners[edge[0]], corners[edge[1]], width, color);
    }

    static void glow(WorldDecor batch, BlockPos block, int tint, int hot, float strength, long now) {
        float pulse = .82f + .18f * (float) Math.sin(now / 170_000_000.0);
        float k = Math.clamp(strength * pulse, 0f, 3.2f);
        if (k <= 0) return;
        Vec3d[] corners = corners(batch.camera(), block, .004 + .001 * Math.min(2, k));
        double spread = Math.sqrt(k);
        for (int[] face : FACES)
            batch.quad(corners[face[0]], corners[face[1]], corners[face[2]], corners[face[3]],
                    Colors.fade(tint, .05f * k));
        for (int[] edge : EDGES) {
            Vec3d a = corners[edge[0]], b = corners[edge[1]];
            batch.line(a, b, .026 * spread, Colors.fade(tint, .12f * k));
            batch.line(a, b, .012 * spread, Colors.fade(tint, .24f * k));
            batch.line(a, b, .0045, Colors.fade(hot, .68f * Math.min(1.3f, k)));
        }
    }

    static void soft(VertexConsumer out, Matrix4f matrix, Vec3d camera, Vec3d right, Vec3d up,
                     BlockPos block, int tint, float strength, long now) {
        float pulse = .82f + .18f * (float) Math.sin(now / 170_000_000.0);
        float k = Math.clamp(strength * pulse, 0f, 3.2f);
        if (k <= 0) return;
        Vec3d center = new Vec3d(block.getX() + .5, block.getY() + .5, block.getZ() + .5).subtract(camera);
        Render3D.halo(out, matrix, center, right, up, .92 * Math.sqrt(k), Colors.fade(tint, .22f * k));
        Render3D.halo(out, matrix, center, right, up, .34 * Math.sqrt(k), Colors.fade(tint, .16f * k));
    }

    private static Vec3d[] corners(Vec3d camera, BlockPos block, double grow) {
        Vec3d origin = new Vec3d(block.getX(), block.getY(), block.getZ()).subtract(camera);
        Vec3d[] corners = new Vec3d[8];
        for (int i = 0; i < 8; i++)
            corners[i] = origin.add((i & 1) == 0 ? -grow : 1 + grow,
                    (i & 2) == 0 ? -grow : 1 + grow,
                    (i & 4) == 0 ? -grow : 1 + grow);
        return corners;
    }
}
