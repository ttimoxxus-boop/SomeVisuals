package com.somevisuals.client.render;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.DepthTestFunction;
import com.mojang.blaze3d.platform.DestFactor;
import com.mojang.blaze3d.platform.SourceFactor;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.somevisuals.client.module.ModuleManager;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.gl.UniformType;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderSetup;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;
import net.minecraft.entity.projectile.ProjectileEntity;
import net.minecraft.entity.projectile.PersistentProjectileEntity;
import net.minecraft.entity.projectile.thrown.EnderPearlEntity;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.util.ActionResult;
import org.joml.Vector3f;
import com.somevisuals.client.util.Colors;
import com.somevisuals.client.utility.FriendManager;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

public final class WorldEffects {
    private static final RenderLayer GLOW = layer("world_glow", new BlendFunction(SourceFactor.SRC_ALPHA, DestFactor.ONE));
    private static final RenderLayer DECOR = layer("world_decor", BlendFunction.TRANSLUCENT);

    static RenderLayer layer(String name, BlendFunction blend) {
        return layer(name, blend, VertexFormat.DrawMode.QUADS);
    }

    static RenderLayer layer(String name, BlendFunction blend, VertexFormat.DrawMode mode) {
        return RenderLayer.of("somevisuals_" + name, RenderSetup.builder(
            RenderPipeline.builder().withLocation(Identifier.of("somevisuals", name))
                    .withVertexShader("core/position_color").withFragmentShader("core/position_color")
                    .withUniform("DynamicTransforms", UniformType.UNIFORM_BUFFER)
                    .withUniform("Projection", UniformType.UNIFORM_BUFFER)
                    .withBlend(blend).withCull(false).withDepthWrite(false)
                    .withDepthTestFunction(DepthTestFunction.LEQUAL_DEPTH_TEST)
                    .withVertexFormat(VertexFormats.POSITION_COLOR, mode).build()).build());
    }
    private static final Map<Entity, Deque<Point>> trails = new HashMap<>();
    private static final Deque<Point> playerTrail = new ArrayDeque<>();
    private static final Deque<Point> rings = new ArrayDeque<>();
    private static ClientWorld world;
    private static Entity localPlayer;
    private static Vec3d takeoff;

    private WorldEffects() {}

    public static void register() {
        WorldRenderEvents.END_MAIN.register(WorldEffects::draw);
        WorldRenderEvents.END_MAIN.register(TargetEspRenderer::draw);
        WorldRenderEvents.END_MAIN.register(CombatVisuals::draw);
        WorldRenderEvents.END_MAIN.register(FakePlayer::draw);
        PlayerKillEffects.register();
        ClientTickEvents.END_CLIENT_TICK.register(WorldEffects::tick);
        AttackEntityCallback.EVENT.register((player, level, hand, target, hit) -> {
            var client = MinecraftClient.getInstance();
            if (!(level instanceof ClientWorld) || player != client.player || player.isSpectator() || target == player) return ActionResult.PASS;
            if (target instanceof net.minecraft.entity.player.PlayerEntity friend && FriendManager.isFriend(friend.getGameProfile().name())) return ActionResult.FAIL;
            boolean crit = target instanceof net.minecraft.entity.LivingEntity && player.fallDistance > 0 && !player.isOnGround() && !player.isSprinting()
                    && !player.isClimbing() && !player.isTouchingWater() && !player.hasVehicle()
                    && !player.hasStatusEffect(net.minecraft.entity.effect.StatusEffects.BLINDNESS)
                    && player.getAttackCooldownProgress(0.5f) > 0.9f;
            if (target instanceof net.minecraft.entity.LivingEntity living && living.isAlive()) ModuleManager.HIT_SOUND.play(crit);
            TargetEspRenderer.onAttack(client, player, target);
            if (target.isInvisible() || !player.canSee(target)) return ActionResult.PASS;
            var particles = ModuleManager.PARTICLES;
            if (particles.active() && (crit ? particles.crits : particles.hits).get()) {
                Sparks.spawn(target.getBoundingBox().getCenter(), particles.count.get().intValue(), crit);
            }
            com.somevisuals.client.hud.HudManager.onAttack(player, target);
            return ActionResult.PASS;
        });
    }

    private static long lifetime(float seconds) {
        return (long) (seconds * 1_000_000_000L);
    }

    private static void tick(MinecraftClient client) {
        TargetEspRenderer.validate(client);
        CombatVisuals.tick(client);
        Sparks.tick(client);
        var player = client.player;
        if (world != client.world || localPlayer != player) {
            world = client.world;
            localPlayer = player;
            trails.clear();
            playerTrail.clear();
            rings.clear();
            takeoff = null;
        }
        if (world == null || player == null || client.isPaused()) return;
        long now = System.nanoTime();
        var tracers = ModuleManager.TRACERS;
        float tracerRange = tracers.range.get();
        if (tracers.isEnabled()) {
            for (Entity entity : VisualCulling.nearby(world, player, tracerRange)) {
                if ((entity instanceof PersistentProjectileEntity || entity instanceof EnderPearlEntity)
                        && ((ProjectileEntity)entity).getOwner() == player && !entity.isInvisible()
                        && entity.squaredDistanceTo(player) < tracerRange * tracerRange
                        && (trails.size() < 64 || trails.containsKey(entity))) {
                    sample(trails.computeIfAbsent(entity, ignored -> new ArrayDeque<>()), center(entity, 1), now, 40);
                }
            }
        }
        long tracerLife = lifetime(tracers.duration.get());
        trails.entrySet().removeIf(entry -> {
            if (entry.getKey().isInvisible()) return true;
            prune(entry.getValue(), now, tracerLife);
            return entry.getValue().isEmpty();
        });
        if (ModuleManager.JUMP_CIRCLES.isEnabled() && takeoff != null && !player.isOnGround() && player.getVelocity().y > 0
                && !player.hasVehicle() && !player.isSpectator() && !player.isTouchingWater()
                && takeoff.squaredDistanceTo(player.getEntityPos()) < 4) {
            if (rings.size() >= 32) rings.removeFirst();
            rings.addLast(new Point(takeoff.add(0, 0.035, 0), now));
        }
        takeoff = player.isOnGround() ? player.getEntityPos() : null;
        prune(rings, now, lifetime(ModuleManager.JUMP_CIRCLES.duration.get()));
    }

    private static void draw(WorldRenderContext context) {
        var client = context.gameRenderer().getClient();
        var player = client.player;
        long now = System.nanoTime();
        boolean bursts = DeathAndTotemEffects.active(client.world, now);
        if (world == null || world != client.world || player == null || player != localPlayer) return;
        var tracers = ModuleManager.TRACERS;
        float tracerRange = tracers.range.get();
        float delta = client.getRenderTickCounter().getTickProgress(false);
        var trail = ModuleManager.TRAILS;
        long trailLife = lifetime(trail.duration.get());
        if (trail.isEnabled() && !player.isInvisible() && !client.options.getPerspective().isFirstPerson()) {
            prune(playerTrail, now, trailLife);
            Vec3d position = center(player, delta);
            Point last = playerTrail.peekLast();
            if (last != null && last.position.squaredDistanceTo(position) > 36) playerTrail.clear();
            if (!client.isPaused()) sample(playerTrail, position, now, 160);
        } else if (player.isInvisible() || client.options.getPerspective().isFirstPerson()) {
            playerTrail.clear();
        } else {
            prune(playerTrail, now, trailLife);
        }
        Matrix4f matrix = context.matrices().peek().getPositionMatrix();
        Vec3d camera = context.worldState().cameraRenderState.pos;
        if (trails.isEmpty() && playerTrail.isEmpty() && rings.isEmpty() && !bursts && !ModuleManager.HAT.active()
                && !ModuleManager.BOXES.active() && !ModuleManager.PARTICLES.active()
                && !ModuleManager.PROJECTILE_PREVIEW.active() && !Sparks.hasParticles()) return;

        var buffer = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        var rotation = context.worldState().cameraRenderState.orientation;
        WorldDecor batch = new WorldDecor(buffer, matrix, camera, WorldDecor.axis(new Vector3f(1,0,0).rotate(rotation)),
                WorldDecor.axis(new Vector3f(0,1,0).rotate(rotation)));
        batch.draw(client, delta, now);
        ProjectilePreview.draw(client, batch, delta);
        var decor = buffer.endNullable();
        if (decor != null) DECOR.draw(decor);

        buffer = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        batch = new WorldDecor(buffer, matrix, camera, batch.right(), batch.up());
        Sparks.draw(batch, delta);
        drawPlayerTrail(batch, now, trailLife);
        if (bursts) DeathAndTotemEffects.draw(batch, now);
        long tracerLife = lifetime(tracers.duration.get());
        double tracerWidth = .018 * tracers.width.get() / 100;
        for (var entry : trails.entrySet()) {
            if (entry.getKey().isInvisible()) continue;
            Point previous = null;
            for (Point point : entry.getValue()) {
                if (previous != null && point.position.squaredDistanceTo(camera) <= tracerRange * tracerRange
                        && previous.position.squaredDistanceTo(camera) <= tracerRange * tracerRange) {
                    batch.line(previous.position.subtract(camera), point.position.subtract(camera), tracerWidth,
                            previous.color(now, tracerLife, tracers.start.get(), tracers.end.get()),
                            point.color(now, tracerLife, tracers.start.get(), tracers.end.get()));
                }
                previous = point;
            }
        }
        float ringRange = ModuleManager.JUMP_CIRCLES.range.get();
        long ringLife = lifetime(ModuleManager.JUMP_CIRCLES.duration.get());
        for (Point ring : rings) {
            if (now - ring.time < ringLife && ring.position.squaredDistanceTo(camera) <= ringRange * ringRange)
                drawRing(batch, ring, now, ringLife);
        }
        var mesh = buffer.endNullable();
        if (mesh != null) GLOW.draw(mesh);
    }

    private static Vec3d center(Entity entity, float delta) {
        return entity.getLerpedPos(delta).add(0, entity.getHeight() * .5, 0);
    }

    private static void sample(Deque<Point> points, Vec3d position, long now, int limit) {
        Point last = points.peekLast();
        if (last != null && last.position.squaredDistanceTo(position) < 0.0016) return;
        if (points.size() >= limit) points.removeFirst();
        points.addLast(new Point(position, now));
    }

    private static void prune(Deque<Point> points, long now, long life) {
        while (!points.isEmpty() && now - points.peekFirst().time >= life) points.removeFirst();
    }

    private static void drawPlayerTrail(WorldDecor batch, long now, long life) {
        if (playerTrail.size() < 2) return;
        var settings = ModuleManager.TRAILS;
        String style = settings.trailStyle.get();
        Vec3d camera = batch.camera();
        var out = batch.out();
        var matrix = batch.matrix();
        double height = .4 * settings.width.get() / 100;
        float rangeSquared = settings.range.get() * settings.range.get();
        int start = settings.start.get(), end = settings.end.get();
        Point previous = null;
        for (Point point : playerTrail) {
            if (previous != null && point.position.squaredDistanceTo(camera) <= rangeSquared
                    && previous.position.squaredDistanceTo(camera) <= rangeSquared) {
                Vec3d a = previous.position.subtract(camera), b = point.position.subtract(camera);
                int colorA = previous.color(now, life, start, end);
                int colorB = point.color(now, life, start, end);
                switch (style) {
                case "Сплошная линия" -> {
                    int first = Colors.fade(start, previous.fade(now, life));
                    int second = Colors.fade(start, point.fade(now, life));
                    Vec3d top = new Vec3d(0, height * 1.5, 0), bottom = top.negate();
                    batch.vertex(a.add(top), first);
                    batch.vertex(b.add(top), second);
                    batch.vertex(b.add(bottom), second);
                    batch.vertex(a.add(bottom), first);
                }
                case "Двойная волна" -> {
                    double waveA = Math.sin(previous.time / 95_000_000.0) * height;
                    double waveB = Math.sin(point.time / 95_000_000.0) * height;
                    for (int side = -1; side <= 1; side += 2) {
                        Vec3d from = a.add(0, side * (waveA + height * .32), 0);
                        Vec3d to = b.add(0, side * (waveB + height * .32), 0);
                        batch.line(from, to, height * .18, Colors.fade(colorA, .25f), Colors.fade(colorB, .25f));
                        batch.line(from, to, height * .05, colorA, colorB);
                    }
                }
                case "Искры" -> {
                    double seed = point.time * .000000047;
                    Vec3d spark = b.add(Math.cos(seed) * height * .32, Math.sin(seed) * height * .55, Math.sin(seed * 1.7) * height * .32);
                    batch.particle(spark, height * .18, "Светлячок", Colors.fade(colorB, .6f));
                    batch.particle(spark, height * .085, "Ромб", Colors.lerp(colorB, colorB | 0xFFFFFF, .55f));
                }
                case "Призма" -> {
                    Vec3d side = b.subtract(a).crossProduct(new Vec3d(0, 1, 0)).normalize().multiply(height * .42);
                    Vec3d top = new Vec3d(0, height * .58, 0);
                    prismFace(batch, a, b, top, side, colorA, colorB, .58f);
                    prismFace(batch, a, b, side, side.multiply(-1), colorA, colorB, .22f);
                    prismFace(batch, a, b, side.multiply(-1), top, colorA, colorB, .36f);
                    batch.line(a.add(top), b.add(top), height * .045, colorA, colorB);
                }
                default -> { for (int side = -1; side <= 1; side += 2) {
                    vertex(out, matrix, a, colorA, .65f);
                    vertex(out, matrix, b, colorB, .65f);
                    vertex(out, matrix, b.add(0, side * height, 0), colorB, 0);
                    vertex(out, matrix, a.add(0, side * height, 0), colorA, 0);
                } }
                }
            }
            previous = point;
        }
    }

    private static void prismFace(WorldDecor batch, Vec3d a, Vec3d b, Vec3d u, Vec3d v, int first, int second, float opacity) {
        batch.vertex(a.add(u), Colors.fade(first, opacity));
        batch.vertex(b.add(u), Colors.fade(second, opacity));
        batch.vertex(b.add(v), Colors.fade(second, opacity));
        batch.vertex(a.add(v), Colors.fade(first, opacity));
    }

    private static void drawRing(WorldDecor batch, Point point, long now, long life) {
        Vec3d center = point.position.subtract(batch.camera());
        float fade = point.fade(now, life);
        float opacity = fade * fade * Math.min(1, (1 - fade) * 10);
        var setting = ModuleManager.JUMP_CIRCLES;
        int color = Colors.lerp(setting.end.get(), setting.start.get(), fade);
        double radius = setting.radius.get() * (1 - fade * fade * fade);
        double thickness = Math.min(radius, setting.thickness.get());
        String style = setting.style.get();
        if (style.equals("Иней") || style.equals("Руны")) {
            for (int i = 0; i < 16; i++) {
                double angle = i * Math.PI / 8 + (style.equals("Руны") ? (1 - fade) * 1.4 : 0);
                Vec3d pos = center.add(Math.cos(angle) * radius, .07 + (1 - fade) * .18, Math.sin(angle) * radius);
                batch.particle(pos, .07 + thickness * .5, style.equals("Иней") ? "Снежинка" : "Звезда", Colors.fade(color, opacity));
            }
        }
        for (int i = 0; i < 48; i++) {
            if (style.equals("Руны") && i % 3 == 2) continue;
            double a = i * Math.PI / 24, b = (i + 1) * Math.PI / 24;
            band(batch.out(), batch.matrix(), center, a, b, radius - thickness, radius, 0, opacity * .8f, color);
            band(batch.out(), batch.matrix(), center, a, b, radius, radius + thickness, opacity * .8f, 0, color);
            if (style.equals("Двойная волна")) {
                band(batch.out(), batch.matrix(), center, a, b, radius * .68 - thickness * .55, radius * .68, 0, opacity * .58f, color);
                band(batch.out(), batch.matrix(), center, a, b, radius * .68, radius * .68 + thickness * .55, opacity * .58f, 0, color);
            }
        }
    }

    private static void band(VertexConsumer out, Matrix4f matrix, Vec3d center, double a, double b,
                             double inner, double outer, float alphaInner, float alphaOuter, int color) {
        vertex(out, matrix, center.add(Math.cos(a) * inner, 0, Math.sin(a) * inner), color, alphaInner);
        vertex(out, matrix, center.add(Math.cos(b) * inner, 0, Math.sin(b) * inner), color, alphaInner);
        vertex(out, matrix, center.add(Math.cos(b) * outer, 0, Math.sin(b) * outer), color, alphaOuter);
        vertex(out, matrix, center.add(Math.cos(a) * outer, 0, Math.sin(a) * outer), color, alphaOuter);
    }

    private static void vertex(VertexConsumer out, Matrix4f matrix, Vec3d point, int color, float alpha) {
        out.vertex(matrix, (float) point.x, (float) point.y, (float) point.z).color(Colors.fade(color, alpha));
    }

    private record Point(Vec3d position, long time) {
        float fade(long now, long life) { return Math.clamp(1f - (now - time) / (float) life, 0, 1); }
        int color(long now, long life, int start, int end) {
            float opacity = fade(now, life);
            return Colors.fade(Colors.lerp(end, start, opacity), opacity * opacity);
        }
    }
}
