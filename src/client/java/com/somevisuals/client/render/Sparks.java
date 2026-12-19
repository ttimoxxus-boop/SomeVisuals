package com.somevisuals.client.render;

import com.somevisuals.client.util.Colors;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.BlockPos;
import java.util.Random;
import static com.somevisuals.client.module.ModuleManager.PARTICLES;

final class Sparks {
    private static final Sparks[] pool = new Sparks[384];
    private static final Random random = new Random();
    private static ClientWorld world;
    private static int cursor;
    private double x,y,z,vx,vy,vz;
    private double previousX, previousY, previousZ;
    private int life, duration;
    private boolean critical;
    private boolean ambient;
    private boolean comet;

    static void spawn(Vec3d center, int count, boolean crit) {
        for (int i = 0; i < count; i++) {
            var p = create(center, 24, false, crit);
            double speed = PARTICLES.speed.get() * (crit ? 1.4 : 1);
            p.vx = random.nextGaussian() * speed;
            p.vy = (random.nextDouble() + 0.2) * speed;
            p.vz = random.nextGaussian() * speed;
        }
    }

    private static Sparks create(Vec3d position, int duration, boolean ambient, boolean critical) {
        int index = cursor;
        cursor = (cursor + 1) % pool.length;
        if (pool[index] == null) pool[index] = new Sparks();
        var p = pool[index];
        p.x = p.previousX = position.x;
        p.y = p.previousY = position.y;
        p.z = p.previousZ = position.z;
        p.life = p.duration = duration;
        p.ambient = ambient;
        p.critical = critical;
        p.comet = false;
        return p;
    }

    static void tick(MinecraftClient client) {
        if (world != client.world) {
            if (world != null) for (var p : pool) if (p != null) p.life = -1;
            world = client.world;
        }
        if (world == null || client.player == null || client.isPaused()) return;
        double gravity = PARTICLES.gravity.get();
        for (var p : pool) if (p != null && p.life >= 0) {
            p.previousX = p.x;
            p.previousY = p.y;
            p.previousZ = p.z;
            p.life--;
            p.x += p.vx; p.y += p.vy; p.z += p.vz;
            if (!p.ambient) {
                p.vx *= .92; p.vz *= .92; p.vy = p.vy * .92 - gravity;
            }
        }
        boolean comets = PARTICLES.shape.is("Комета");
        if (PARTICLES.active() && PARTICLES.ambient.get() && !comets && client.player.age % 3 == 0) {
            double radius = PARTICLES.radius.get();
            Vec3d center = client.player.getBoundingBox().getCenter();
            for (int i = 0; i < Math.max(1, PARTICLES.count.get().intValue() / 4); i++) {
                double angle = random.nextDouble() * 2 * Math.PI;
                double distance = Math.sqrt(2.25 + random.nextDouble() * (radius * radius - 2.25));
                Vec3d position = center.add(Math.cos(angle) * distance, (random.nextDouble() - .5) * 5,
                        Math.sin(angle) * distance);
                if (!world.getBlockState(BlockPos.ofFloored(position)).isAir()) continue;
                var p = create(position, random.nextInt(45, 85), true, false);
                double heading = random.nextDouble() * 2 * Math.PI;
                double speed = PARTICLES.speed.get() * random.nextDouble(.12, .32);
                p.vx = Math.cos(heading) * speed;
                p.vz = Math.sin(heading) * speed;
                p.vy = random.nextDouble(-.45, .45) * speed;
            }
        }
        if (PARTICLES.active() && PARTICLES.ambient.get() && comets && client.player.age % 17 == 0) {
            double radius = PARTICLES.radius.get();
            Vec3d pos = client.player.getEntityPos().add(random.nextDouble(-radius, radius), random.nextDouble(7, 13), random.nextDouble(-radius, radius));
            if (!world.getBlockState(BlockPos.ofFloored(pos)).isAir()) return;
            var p = create(pos, 28, true, false);
            p.comet = true;
            p.vx = random.nextDouble(.12, .23);
            p.vy = random.nextDouble(-.48, -.32);
            p.vz = random.nextDouble(-.11, .11);
        }
    }

    static void draw(WorldDecor batch, float delta) {
        String shape = PARTICLES.shape.get();
        float size = PARTICLES.size.get();
        int tint = PARTICLES.tint.get();
        for (var p : pool) if (p != null && p.life >= 0) {
            Vec3d pos = new Vec3d(p.previousX + (p.x - p.previousX) * delta,
                    p.previousY + (p.y - p.previousY) * delta,
                    p.previousZ + (p.z - p.previousZ) * delta).subtract(batch.camera());
            if (pos.lengthSquared() > 1024) continue;
            float age = Math.clamp((p.duration - p.life - 1 + delta) / p.duration, 0, 1);
            float fade = smooth(age / (p.ambient ? .18f : .08f)) * smooth((1 - age) / .42f);
            double s = size * (p.ambient ? .55 + .45 * fade : Math.sqrt(1 - age)) * (p.critical ? 1.4 : 1);
            if (p.comet) {
                Vec3d velocity = new Vec3d(p.vx, p.vy, p.vz);
                batch.line(pos.subtract(velocity.multiply(4)), pos, s * .7, tint & 0xFFFFFF, Colors.fade(tint, fade));
                batch.particle(pos, s * 1.5, "Искра", Colors.fade(0xFFE8DCFF, fade));
                for (int i = 1; i <= 10; i++) {
                    double trail = i * .54;
                    Vec3d point = pos.subtract(velocity.multiply(trail))
                            .add(Math.sin(i * 2.4 + p.vx * 31) * trail * .05, 0, Math.cos(i * 2.4) * trail * .06);
                    batch.particle(point, s * (1 - i * .073), "Ромб", Colors.fade(tint, fade * (1 - i / 11f)));
                }
            } else batch.particle(pos, s, "Комета".equals(shape) ? "Искра" : shape, Colors.fade(tint, fade));
        }
    }

    static boolean hasParticles() {
        for (var particle : pool) if (particle != null && particle.life >= 0) return true;
        return false;
    }

    private static float smooth(float t) {
        t = Math.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }
}
