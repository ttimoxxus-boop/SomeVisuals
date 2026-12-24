package com.somevisuals.client.render;

import com.somevisuals.client.hud.HudDraw;
import com.somevisuals.client.module.ModuleManager;
import com.somevisuals.client.module.visual.ParticleEffectModule;
import com.somevisuals.client.util.Colors;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayDeque;
import java.util.Deque;

public final class DeathAndTotemEffects {
    private static final Deque<Burst> bursts = new ArrayDeque<>();
    private static final ItemStack TOTEM = new ItemStack(Items.TOTEM_OF_UNDYING);
    private static ClientWorld activeWorld;
    private static long totemStart, totemLife;

    private DeathAndTotemEffects() {}

    private static void spawn(ClientWorld world, LivingEntity entity, ParticleEffectModule module) {
        resetWorld(world);
        if (bursts.size() >= 24) bursts.removeFirst();
        bursts.addLast(new Burst(entity.getEntityPos(), entity.getHeight(), System.nanoTime(),
                (long) (module.duration.get() * 1_000_000_000L), module.size.get(), module.color.get(),
                module.style.get(), module));
    }

    public static void spawnTotem(ClientWorld world, LivingEntity entity) {
        var module = ModuleManager.TOTEM_EFFECT;
        spawn(world, entity, module);
        totemStart = System.nanoTime();
        totemLife = (long) (module.duration.get() * 1_000_000_000L);
    }

    public static void drawTotem(DrawContext ctx, ClientWorld world) {
        var module = ModuleManager.TOTEM_EFFECT;
        if (world == null || activeWorld != world || totemLife == 0 || !module.isEnabled() || !module.compact.get()) return;
        float progress = (System.nanoTime() - totemStart) / (float) totemLife;
        if (progress >= 1f) return;
        float x = ctx.getScaledWindowWidth() / 2f, y = ctx.getScaledWindowHeight() * .69f;
        float fade = Math.min(1, progress * 12) * (1 - progress);
        float radius = 12 + 19 * progress;
        int tint = Colors.fade(module.color.get(), fade);
        Render2D.circleOutline(ctx, x, y, radius, 1.2f, tint);
        Render2D.circleOutline(ctx, x, y, radius + 3, .7f, Colors.fade(tint, .45f));
        float size = (14 + (float) Math.sin(progress * Math.PI) * 10)
                * Math.min(1, Math.min(progress * 12, (1 - progress) * 7));
        if (size > .1f) HudDraw.item(ctx, TOTEM, x - size / 2, y - size / 2, size);
    }

    static boolean active(ClientWorld world, long now) {
        resetWorld(world);
        bursts.removeIf(burst -> now - burst.start >= burst.life || !burst.module.isEnabled());
        return !bursts.isEmpty();
    }

    private static void resetWorld(ClientWorld world) {
        if (activeWorld != world) {
            bursts.clear();
            activeWorld = world;
            totemLife = 0;
        }
    }

    static void draw(WorldDecor batch, VertexConsumer out, long now) {
        for (Burst burst : bursts) {
            if (burst.position.squaredDistanceTo(batch.camera()) > 1024) continue;
            double t = (now - burst.start) / (double) burst.life;
            double travel = 1 - Math.pow(1 - t, 3);
            float fade = (float) (Math.min(1, t * 14) * (1 - t) * (1 - t));
            int color = Colors.fade(burst.color, fade);
            Vec3d anchor = burst.position.subtract(batch.camera()).add(0, burst.height * .45, 0);
            for (int i = 0; i < 28; i++) {
                double angle = i * Math.PI * 2 / 28;
                double radius = .15 + travel * (.45 + (i % 5) * .13);
                double height = ((i % 7) - 3) * .12 + travel * .45;
                switch (burst.style) {
                    case "Души" -> { radius *= .52; height += travel * .9; angle += travel * 2; }
                    case "Портал" -> { radius = .75 - travel * .55; angle += t * 6; }
                    case "Чары" -> { radius *= .85; height = (i % 3) * .25 + t * .4; angle -= t * 2.5; }
                    case "Звёзды" -> { radius *= .6 + .4 * Math.cos(angle * 5); height = t * .7; }
                }
                radius *= .78;
                Vec3d center = anchor.add(Math.cos(angle) * radius * burst.size, height * burst.size,
                        Math.sin(angle) * radius * burst.size);
                double size = burst.size * (.035 + (i % 4) * .012) * (1 - .55 * t);
                if (burst.style.equals("Звёзды")) {
                    int star = Colors.lerp(burst.color, 0xFFFFFFFF, .88f);
                    Render3D.particleSprite(out, batch.matrix(), center, batch.right(), batch.up(),
                            size * 4.1, 0, 15, (float) t, Colors.fade(star, fade * .95f));
                }
                Render3D.halo(out, batch.matrix(), center, batch.right(), batch.up(), size * 2, color);
            }
        }
    }

    private record Burst(Vec3d position, float height, long start, long life, float size, int color,
                         String style, ParticleEffectModule module) {}
}
