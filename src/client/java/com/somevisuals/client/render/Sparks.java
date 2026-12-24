package com.somevisuals.client.render;

import com.somevisuals.client.util.Colors;
import com.somevisuals.client.util.Anim;
import com.somevisuals.client.module.visual.Visuals.Particles.Shape;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.render.VertexConsumer;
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
    private boolean snow;
    private boolean falling, dust;
    private double spin;
    private Shape variant;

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
        p.life = p.duration = Math.max(1, Math.round(duration * PARTICLES.lifetime.get() / 100));
        p.ambient = ambient;
        p.critical = critical;
        p.comet = false;
        p.snow = false;
        p.falling = p.dust = false;
        p.spin = random.nextDouble() * Math.TAU;
        int variant = random.nextInt(Shape.MIX.ordinal() - 1);
        p.variant = Shape.byIndex(variant < Shape.COMET.ordinal() ? variant : variant + 1);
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
            if (p.snow || p.falling || p.dust) {
                var block = BlockPos.ofFloored(p.x, p.y, p.z);
                if (world.getBlockState(block).isSolidBlock(world, block)) {
                    if (p.snow || p.dust || p.vy >= -.018) { p.life = -1; continue; }
                    p.x = p.previousX; p.y = p.previousY; p.z = p.previousZ;
                    p.vy *= -PARTICLES.bounce.get() / 100;
                    p.vx *= .68; p.vz *= .68;
                    if (p.vy < .015) p.life = Math.min(7, p.life);
                }
            }
            if (p.falling) p.vy = Math.max(-.55, p.vy - Math.max(.012, gravity));
            else if (!p.ambient) {
                p.vx *= .92; p.vz *= .92; p.vy = p.vy * .92 - gravity;
            }
        }
        boolean comets = PARTICLES.shape.is(Shape.COMET.label);
        if (PARTICLES.motion.is("Снег")) {
            if (PARTICLES.active() && PARTICLES.ambient.get()) spawnSnow(client);
            return;
        }
        if (PARTICLES.active() && PARTICLES.ambient.get() && !comets && client.player.age % 3 == 0) {
            double radius = PARTICLES.radius.get();
            Vec3d center = client.player.getBoundingBox().getCenter();
            for (int i = 0; i < Math.max(1, PARTICLES.count.get().intValue() / 4); i++) {
                double angle = random.nextDouble() * 2 * Math.PI;
                double distance = Math.sqrt(2.25 + random.nextDouble() * (radius * radius - 2.25));
                boolean falling = PARTICLES.floorMode(), dust = PARTICLES.dustMode();
                double height = falling ? random.nextDouble(.35, 1) * PARTICLES.spawnHeight.get()
                        : dust ? random.nextDouble(-.87, -.57) : random.nextDouble(-.25, 3.75);
                Vec3d position = center.add(Math.cos(angle) * distance, height,
                        Math.sin(angle) * distance);
                if (!world.getBlockState(BlockPos.ofFloored(position)).isAir()) continue;
                var p = create(position, random.nextInt(45, 85), true, false);
                double heading = random.nextDouble() * 2 * Math.PI;
                double speed = PARTICLES.speed.get() * random.nextDouble(.12, .32);
                p.vx = Math.cos(heading) * speed;
                p.vz = Math.sin(heading) * speed;
                p.falling = falling; p.dust = dust;
                p.vy = falling ? -.03 : dust ? .006 : random.nextDouble(-.45, .45) * speed;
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

    private static void spawnSnow(MinecraftClient client) {
        double radius = PARTICLES.radius.get();
        double speed = PARTICLES.speed.get();
        Vec3d center = client.player.getEntityPos();
        for (int i = 0; i < Math.max(1, PARTICLES.count.get().intValue() / 4); i++) {
            double angle = random.nextDouble() * Math.TAU;
            double distance = Math.sqrt(random.nextDouble()) * radius;
            Vec3d point = center.add(Math.cos(angle) * distance,
                    random.nextDouble(.45, 1) * PARTICLES.spawnHeight.get(), Math.sin(angle) * distance);
            if (!world.getBlockState(BlockPos.ofFloored(point)).isAir()) continue;
            var p = create(point, random.nextInt(90, 150), true, false);
            p.snow = true;
            p.vx = random.nextDouble(-.18, .18) * speed;
            p.vy = -(.025 + speed * random.nextDouble(.28, .55));
            p.vz = random.nextDouble(-.18, .18) * speed;
        }
    }

    static void drawSoft(WorldDecor batch, VertexConsumer out, float delta) {
        if (!PARTICLES.active()) return;
        float base = PARTICLES.size.get();
        int tint = PARTICLES.tint.get();
        Shape shape = Shape.fromLabel(PARTICLES.shape.get());
        for (var p : pool) {
            if (p == null || p.life < 0 || p.ambient && !PARTICLES.ambient.get()
                    || p.snow && !PARTICLES.motion.is("Снег")) continue;
            Vec3d pos = p.position(delta).subtract(batch.camera());
            if (pos.lengthSquared() > 1024) continue;
            float age = p.age(delta), fade = p.fade(age);
            double size = p.size(base, age, fade);
            int color = p.snow ? 0xFFF4FAFF : p.comet ? 0xFFE8DCFF
                    : PARTICLES.dualTint.get() ? Colors.lerp(tint, PARTICLES.endTint.get(), smooth(age)) : tint;
            if (p.snow) {
                double drift = (p.duration - p.life + delta) * .075 + p.duration;
                pos = pos.add(Math.sin(drift) * .13, 0, Math.cos(drift) * .13);
                fade *= (float) (.72 + .28 * Math.sin(drift * 2));
                size *= .65 + (p.duration % 7) * .14;
            }
            if (p.critical) color = Colors.lerp(color, color | 0xFFFFFF, .45f);
            double spin = p.spin + age * (p.ambient ? 1.4 : 4) * PARTICLES.rotation.get();
            Shape visual = p.snow ? Shape.FROST : p.comet ? Shape.COMET : shape == Shape.MIX ? p.variant : shape;
            if (visual == Shape.STARFLARE) {
                color = Colors.lerp(color, 0xFFFFFFFF, .88f);
                spin = 0;
            }
            Render3D.particleSprite(out, batch.matrix(), pos, batch.right(), batch.up(),
                    size * (p.comet ? 2.8 : visual == Shape.STARFLARE ? 2.7 : 2.3),
                    spin, visual.ordinal(), age, Colors.fade(color, fade * .84f));
            if (p.comet) {
                Vec3d velocity = new Vec3d(p.vx, p.vy, p.vz);
                for (int i = 1; i <= 8; i++) {
                    Vec3d point = pos.subtract(velocity.multiply(i * .49));
                    Render3D.halo(out, batch.matrix(), point, batch.right(), batch.up(), size * (1.7 - i * .14), Colors.fade(tint, fade * (1 - i / 9f) * .6f));
                }
            }
        }
    }

    private Vec3d position(float delta) {
        return new Vec3d(Anim.lerp(previousX, x, delta), Anim.lerp(previousY, y, delta), Anim.lerp(previousZ, z, delta));
    }

    private float age(float delta) {
        return Anim.advance((duration - life - 1f) / duration, delta, duration);
    }

    private float fade(float age) {
        return smooth(age / (ambient ? .18f : .08f)) * smooth((1 - age) / .42f);
    }

    private double size(float base, float age, float fade) {
        return base * (ambient ? .55 + .45 * fade : Math.sqrt(1 - age)) * (critical ? 1.4 : 1);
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
