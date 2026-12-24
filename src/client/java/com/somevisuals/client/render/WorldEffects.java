package com.somevisuals.client.render;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.somevisuals.client.module.ModuleManager;
import com.somevisuals.client.util.Anim;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.render.RenderLayer;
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
import net.minecraft.util.math.Vec3d;
import org.joml.Matrix4f;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

public final class WorldEffects {
    private static final Vec3d GROUND_X = new Vec3d(1, 0, 0), GROUND_Z = new Vec3d(0, 0, 1);
    static final RenderLayer GLOW = layer("world_glow", Render3D.ADDITIVE);
    private static final RenderLayer DECOR = layer("world_decor", BlendFunction.TRANSLUCENT);

    static RenderLayer layer(String name, BlendFunction blend) {
        return layer(name, blend, VertexFormat.DrawMode.QUADS);
    }

    static RenderLayer layer(String name, BlendFunction blend, VertexFormat.DrawMode mode) {
        return Render3D.colorLayer(name, blend, mode);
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
        boolean hideTrail = player.isInvisible() || (client.options.getPerspective().isFirstPerson() && !trail.firstPerson.get());
        if (trail.isEnabled() && !hideTrail) {
            prune(playerTrail, now, trailLife);
            Vec3d position = center(player, delta);
            Point last = playerTrail.peekLast();
            if (last != null && last.position.squaredDistanceTo(position) > 36) playerTrail.clear();
            if (!client.isPaused()) sample(playerTrail, position, now, 160);
        } else if (hideTrail) {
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
        var prediction = ProjectilePreview.compute(client, batch, delta);
        batch.draw(client, delta, now);
        if (prediction != null) ProjectilePreview.draw(prediction, batch, now);
        var decor = buffer.endNullable();
        if (decor != null) DECOR.draw(decor);

        buffer = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        batch = new WorldDecor(buffer, matrix, camera, batch.right(), batch.up());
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
        if (ModuleManager.JUMP_CIRCLES.isEnabled()) for (Point ring : rings) {
            if (now - ring.time < ringLife && ring.position.squaredDistanceTo(camera) <= ringRange * ringRange)
                 drawRing(batch, ring, now, ringLife);
        }
        if (prediction != null) ProjectilePreview.drawGlow(prediction, batch, now);
        var mesh = buffer.endNullable();
        if (mesh != null) GLOW.draw(mesh);
        var glow = Render3D.radialGlowLayer();
        var soft = Tessellator.getInstance().begin(glow.getDrawMode(), glow.getVertexFormat());
        Sparks.drawSoft(batch, soft, delta);
        if (bursts) DeathAndTotemEffects.draw(batch, soft, now);
        drawSoftTrail(batch, soft, now, trailLife);
        if (prediction != null) ProjectilePreview.drawSoft(prediction, batch, soft, now);
        if (ModuleManager.JUMP_CIRCLES.isEnabled()) for (Point ring : rings) {
            if (ring.position.squaredDistanceTo(camera) > ringRange * ringRange) continue;
            var settings = ModuleManager.JUMP_CIRCLES;
            float age = 1 - ring.fade(now, ringLife);
            float opacity = (1 - age) * (1 - age) * Math.min(1, age * 10);
            double radius = settings.radius.get() * Anim.easeOutCubic(age);
            double reach = Math.min(radius * .8, settings.thickness.get() * 2.4);
            int color = Colors.fade(Colors.lerp(settings.start.get(), settings.end.get(), age), opacity);
            Vec3d origin = ring.position.subtract(camera);
            if (settings.style.is("Созвездие")) {
                JumpPatterns.constellation(batch, soft, origin, settings.radius.get(), reach, age, settings);
                Render3D.ring(soft, matrix, origin, radius, reach, Colors.fade(color, .36f));
                continue;
            }
            Render3D.halo(soft, matrix, origin, GROUND_X, GROUND_Z, radius + reach, Colors.fade(color, .14f));
            Render3D.ring(soft, matrix, origin, radius, reach, color);
            if (settings.style.is("Двойная волна")) Render3D.ring(soft, matrix, origin, radius * .68, reach * .65, Colors.fade(color, .65f));
        }
        var softMesh = soft.endNullable();
        if (softMesh != null) glow.draw(softMesh);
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

    private static void drawSoftTrail(WorldDecor batch, VertexConsumer out, long now, long life) {
        if (playerTrail.size() < 2) return;
        var settings = ModuleManager.TRAILS;
        double width = .32 * settings.width.get() / 100;
        double glow = settings.glow.get() / 100.0;
        double range = settings.range.get();
        String style = settings.trailStyle.get();
        int start = settings.start.get(), end = settings.end.get();
        if (style.equals("Сплошная линия")) end = start;
        if (style.equals("Лавандовая лента")) {
            start = lavender(start, 0xFFD8B8FF);
            end = lavender(end, 0xFF8970D8);
        }
        Point head = playerTrail.peekLast();
        Point previous = null;
        for (Point point : playerTrail) {
            if (previous != null && previous.position.squaredDistanceTo(batch.camera()) <= range * range
                    && point.position.squaredDistanceTo(batch.camera()) <= range * range) {
                Vec3d a = previous.position.subtract(batch.camera()), b = point.position.subtract(batch.camera());
                Vec3d axis = b.subtract(a).normalize();
                if (axis.lengthSquared() > 0) {
                    Vec3d u = axis.crossProduct(Math.abs(axis.y) < .95 ? new Vec3d(0, 1, 0) : new Vec3d(1, 0, 0)).normalize();
                    Vec3d v = axis.crossProduct(u);
                    int ca = trailColor(previous, now, life, start, end);
                    int cb = trailColor(point, now, life, start, end);
                    switch (style) {
                        case "Двойная волна" -> {
                            for (int sign = -1; sign <= 1; sign += 2) {
                                double ya = sign * width * (.55 + .35 * Math.sin(previous.time / 95_000_000.0));
                                double yb = sign * width * (.55 + .35 * Math.sin(point.time / 95_000_000.0));
                                trailBeam(batch, out, a.add(0, ya, 0), b.add(0, yb, 0), u, v, width * .62, ca, cb);
                            }
                        }
                        case "Сплошная линия" -> {
                            Vec3d vertical = new Vec3d(0, width * 1.45, 0);
                            Render3D.trailWall(out, batch.matrix(), a, b, vertical, (float) glow, ca, cb);
                        }
                        case "Лента" -> Render3D.ribbon(out, batch.matrix(), a, b, v.multiply(width * 1.65), v.multiply(width * 1.65), ca, cb);
                        case "Лавандовая лента" -> {
                            double first = (previous.time - head.time) / 180_000_000.0;
                            double last = (point.time - head.time) / 180_000_000.0;
                            Vec3d ra = u.multiply(Math.sin(first)).add(v.multiply(Math.cos(first))).multiply(width * 1.14);
                            Vec3d rb = u.multiply(Math.sin(last)).add(v.multiply(Math.cos(last))).multiply(width * 1.14);
                            Render3D.ribbon(out, batch.matrix(), a, b, ra, rb, ca, cb);
                            Render3D.beam(out, batch.matrix(), a.add(ra.multiply(.77)), b.add(rb.multiply(.77)), v, width * .24,
                                    Colors.fade(ca, .66f), Colors.fade(cb, .66f));
                        }
                        case "Комета" -> {
                            double from = previous.fade(now, life), to = point.fade(now, life);
                            for (int i = 0; i < 3; i++) {
                                double angle = i * Math.PI / 3;
                                Vec3d cross = u.multiply(Math.cos(angle)).add(v.multiply(Math.sin(angle)));
                                Render3D.taperedBeam(out, batch.matrix(), a, b, cross,
                                        width * (.12 + 1.55 * from * from), width * (.12 + 1.55 * to * to),
                                        Colors.fade(ca, .48f), Colors.fade(cb, .48f));
                            }
                            if (point == head) Render3D.halo(out, batch.matrix(), b, batch.right(), batch.up(), width * 1.55,
                                    Colors.lerp(cb, cb | 0xFFFFFF, .62f));
                        }
                        case "Искры" -> {
                            if (Math.floorDiv(point.time, 48_000_000L) == Math.floorDiv(previous.time, 48_000_000L)) break;
                            double elapsed = (now - point.time) / 1e9;
                            double spin = elapsed * 3.2 + Math.floorMod(point.time, 7_000_000_000L) / 91_000_000.0;
                            for (int i = 0; i < 3; i++) {
                                double angle = spin + i * Math.TAU / 3;
                                Vec3d offset = u.multiply(Math.cos(angle)).add(v.multiply(Math.sin(angle)));
                                Render3D.sprite(out, batch.matrix(), b.add(offset.multiply(width * (.27 + elapsed * .76))),
                                        batch.right(), batch.up(), width * (.69 - .13 * i), angle, 4,
                                        Colors.fade(cb, 1f - .17f * i));
                            }
                        }
                    }
                }
            }
            previous = point;
        }
    }

    private static int lavender(int color, int tint) {
        return (color & 0xFF000000) | (Colors.lerp(color, tint, .83f) & 0xFFFFFF);
    }

    private static int trailColor(Point point, long now, long life, int start, int end) {
        float remaining = point.fade(now, life);
        float tail = Math.min(1, remaining / .35f);
        return Colors.fade(Colors.lerp(end, start, remaining), tail * tail * (3 - 2 * tail));
    }

    private static void trailBeam(WorldDecor batch, VertexConsumer out, Vec3d a, Vec3d b, Vec3d u, Vec3d v,
                                  double width, int ca, int cb) {
        for (int i = 0; i < 3; i++) {
            double angle = i * Math.PI / 3;
            Vec3d side = u.multiply(Math.cos(angle)).add(v.multiply(Math.sin(angle)));
            Render3D.beam(out, batch.matrix(), a, b, side, width, Colors.fade(ca, .48f), Colors.fade(cb, .48f));
        }
    }

    private static void drawRing(WorldDecor batch, Point point, long now, long life) {
        Vec3d center = point.position.subtract(batch.camera());
        float fade = point.fade(now, life);
        float opacity = fade * fade * Math.min(1, (1 - fade) * 10);
        var setting = ModuleManager.JUMP_CIRCLES;
        int color = Colors.lerp(setting.end.get(), setting.start.get(), fade);
        double radius = setting.radius.get() * Anim.easeOutCubic(1 - fade);
        double thickness = Math.min(radius, setting.thickness.get());
        String style = setting.style.get();
        if (style.equals("Созвездие")) return;
        if (style.equals("Соты")) {
            JumpPatterns.drawHoneycomb(batch, center, setting.radius.get(), thickness, 1 - fade, setting);
            return;
        }
        if (style.equals("Руны")) {
            ReferenceSigils.draw(batch, center, radius, thickness, opacity, 1 - fade, true);
            return;
        }
        if (style.equals("Иней")) {
            for (int i = 0; i < 16; i++) {
                double angle = i * Math.PI / 8;
                Vec3d pos = center.add(Math.cos(angle) * radius, .07 + (1 - fade) * .18, Math.sin(angle) * radius);
                batch.particle(pos, .07 + thickness * .5, "Снежинка", Colors.fade(color, opacity));
            }
        }
    }

    static void band(VertexConsumer out, Matrix4f matrix, Vec3d center, double a, double b,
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
