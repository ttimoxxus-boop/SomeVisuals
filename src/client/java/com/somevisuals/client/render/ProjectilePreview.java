package com.somevisuals.client.render;

import com.somevisuals.client.module.ModuleManager;
import com.somevisuals.client.module.visual.Visuals;
import com.somevisuals.client.util.Colors;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.item.BowItem;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.util.Arm;
import net.minecraft.util.Hand;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.util.ArrayList;
import java.util.List;

final class ProjectilePreview {
    private record Shot(Hand hand, double speed, double gravity, double waterDrag, double lift, int ticks) {}

    static final class Path {
        final List<Vec3d> points = new ArrayList<>();
        final List<Double> distances = new ArrayList<>();
        double length;
        boolean hitBlock;
        boolean hitEntity;
        boolean finished;
        BlockPos hitBlockPos;

        boolean visible() {
            return points.size() > 1;
        }
    }

    private ProjectilePreview() {}

    static Path compute(MinecraftClient client, WorldDecor batch, float delta) {
        var settings = ModuleManager.PROJECTILE_PREVIEW;
        var player = client.player;
        if (!settings.active() || player == null || client.world == null || player.isSpectator()) return null;
        Shot shot = player.isUsingItem() ? shot(player, player.getActiveHand(), settings) : shot(player, Hand.MAIN_HAND, settings);
        if (shot == null && !player.isUsingItem()) shot = shot(player, Hand.OFF_HAND, settings);
        if (shot == null) return null;

        Vec3d forward = player.getRotationVec(delta);
        double yaw = Math.toRadians(player.getYaw());
        Vec3d right = new Vec3d(-Math.cos(yaw), 0, -Math.sin(yaw));
        Vec3d position = player.getLerpedPos(delta).add(0, player.getEyePos().y - player.getEntityPos().y - .1, 0);
        Vec3d motion = player.getVelocity();
        Vec3d velocity = forward.add(0, shot.lift, 0).normalize().multiply(shot.speed)
                .add(motion.x, player.isOnGround() ? 0 : motion.y, motion.z);
        boolean rightHand = (player.getMainArm() == Arm.RIGHT) == (shot.hand == Hand.MAIN_HAND);
        double side = rightHand ? 1 : -1;
        boolean first = client.options.getPerspective().isFirstPerson();
        Vec3d visibleStart = first
                ? batch.camera().add(forward.multiply(.65)).add(batch.right().multiply(.40 * side)).add(batch.up().multiply(-.27))
                : position.add(forward.multiply(.24)).add(right.multiply(.30 * side)).add(0, -.26, 0);
        var hand = ModuleManager.HAND_ANIMATIONS;
        if (first && hand.isEnabled() && !hand.onlySword.get() && (shot.hand == Hand.MAIN_HAND || hand.offhand.get())) {
            visibleStart = visibleStart.add(batch.right().multiply(hand.horizontal.get() * side))
                    .add(batch.up().multiply(hand.vertical.get())).subtract(forward.multiply(hand.depth.get()));
        }

        Path path = new Path();
        Vec3d camera = batch.camera();
        Vec3d handOffset = visibleStart.subtract(position);
        double distance = 0;
        path.points.add(visibleStart.subtract(camera));
        for (int i = 0; i < shot.ticks; i++) {
            Vec3d next = position.add(velocity);
            if (!client.world.isChunkLoaded(BlockPos.ofFloored(next))) break;
            var hit = client.world.raycast(new RaycastContext(position, next, RaycastContext.ShapeType.COLLIDER,
                    RaycastContext.FluidHandling.NONE, player));
            boolean blocked = hit.getType() != HitResult.Type.MISS;
            BlockPos hitBlockPos = blocked ? hit.getBlockPos() : null;
            if (blocked) next = hit.getPos();
            var entityHit = ProjectileUtil.getEntityCollision(client.world, player, position, next,
                    new Box(position, next).expand(1), entity -> entity.canBeHitByProjectile() && !entity.isSpectator()
                            && !player.isConnectedThroughVehicle(entity), .15f);
            if (entityHit != null) {
                if (entityHit.getEntity().isInvisible() || !player.canSee(entityHit.getEntity())) break;
                next = entityHit.getPos();
            }
            distance += position.distanceTo(next);
            boolean finished = blocked || entityHit != null;
            double blend = Math.clamp(distance / 2.8, 0, 1);
            Vec3d visibleEnd = finished ? next : next.add(handOffset.multiply((1 - blend) * (1 - blend)));
            path.points.add(visibleEnd.subtract(camera));
            if (finished) {
                path.finished = true;
                path.hitBlock = blocked;
                path.hitEntity = entityHit != null;
                path.hitBlockPos = entityHit == null ? hitBlockPos : null;
                break;
            }
            position = next;
            double drag = client.world.getFluidState(BlockPos.ofFloored(position)).isIn(FluidTags.WATER) ? shot.waterDrag : .99;
            velocity = velocity.multiply(drag).add(0, -shot.gravity, 0);
        }
        if (!path.visible()) return null;
        double walked = 0;
        path.distances.add(0d);
        for (int i = 1; i < path.points.size(); i++) {
            walked += path.points.get(i).distanceTo(path.points.get(i - 1));
            path.distances.add(walked);
        }
        path.length = walked;
        return path;
    }

    private static Shot shot(ClientPlayerEntity player, Hand hand, Visuals.ProjectilePreview settings) {
        var stack = player.getStackInHand(hand);
        boolean drawing = player.isUsingItem() && player.getActiveHand() == hand;
        if (settings.bow.get() && drawing && stack.isOf(Items.BOW)) {
            float speed = BowItem.getPullProgress(player.getItemUseTime()) * 3;
            return speed >= .3f ? new Shot(hand, speed, .05, .6, 0, 90) : null;
        }
        if (settings.trident.get() && drawing && stack.isOf(Items.TRIDENT) && player.getItemUseTime() >= 10)
            return new Shot(hand, 2.5, .05, .99, 0, 90);
        if (drawing) return null;
        if (settings.crossbow.get() && stack.isOf(Items.CROSSBOW)) {
            var charge = stack.get(DataComponentTypes.CHARGED_PROJECTILES);
            if (charge != null && !charge.isEmpty()) {
                boolean rocket = charge.getProjectiles().getFirst().isOf(Items.FIREWORK_ROCKET);
                return rocket ? new Shot(hand, 1.6, 0, 1, 0, 24) : new Shot(hand, 3.15, .05, .6, 0, 90);
            }
        }
        if (settings.pearl.get() && stack.isOf(Items.ENDER_PEARL) || settings.throwables.get()
                && (stack.isOf(Items.SNOWBALL) || stack.isOf(Items.EGG))) return new Shot(hand, 1.5, .03, .8, 0, 90);
        if (settings.bottles.get()) {
            if (stack.isOf(Items.SPLASH_POTION) || stack.isOf(Items.LINGERING_POTION)) return new Shot(hand, .5, .05, .8, .36, 70);
            if (stack.isOf(Items.EXPERIENCE_BOTTLE)) return new Shot(hand, .7, .07, .8, .36, 70);
        }
        return null;
    }

    static void draw(Path path, WorldDecor batch, long now) {
        var settings = ModuleManager.PROJECTILE_PREVIEW;
        int color = settings.tint.get();
        double width = .016 * settings.width.get();
        boolean glow = settings.glow.get();
        double phase = now % 1_800_000_000L / 1_800_000_000.0 * Math.TAU;
        int steps = path.points.size() - 1;
        for (int i = 0; i < steps; i++) {
            Vec3d a = path.points.get(i), b = path.points.get(i + 1);
            float tone = (float) (1 - path.distances.get(i) / Math.max(path.length, .0001));
            int ink = glow ? Colors.fade(color, .62f + .38f * tone) : color;
            switch (settings.style.get()) {
                case "Штрих" -> {
                    int pieces = Math.max(1, (int) Math.ceil(a.distanceTo(b) / .4));
                    for (int j = 0; j < pieces; j++) batch.line(a.lerp(b, j / (double) pieces), a.lerp(b, (j + .63) / pieces), width, ink);
                }
                case "Импульс" -> {
                    int light = Colors.fade(ink, .63f + .37f * (float) Math.cos(i * .48 - phase));
                    batch.line(a, b, width * 3.1, Colors.fade(light, .22f));
                    batch.line(a, b, width, light);
                }
                case "Лента" -> {
                    batch.line(a, b, width * 3.4, Colors.fade(ink, .28f));
                    batch.line(a, b, width * .75, Colors.lerp(ink, ink | 0xFFFFFF, .48f));
                }
                case "Созвездие" -> {
                    batch.line(a, b, width * .55, Colors.fade(ink, .6f));
                    if (i % 2 == 0) ParticleGeometry.draw(batch, b, width * 3.2, "Северные искры", ink, i * .7);
                }
                default -> batch.line(a, b, width, ink);
            }
        }
        if (path.finished && settings.impact.get() && path.hitBlockPos != null)
            PredictionBlockGlow.base(batch, path.hitBlockPos, color, .007 * settings.width.get());
        if (path.finished && settings.impact.get())
            ParticleGeometry.draw(batch, path.points.getLast(), .15, "Пульс", path.hitEntity ? 0xFFFFCB79 : color, 0);
    }

    static void drawGlow(Path path, WorldDecor batch, long now) {
        var settings = ModuleManager.PROJECTILE_PREVIEW;
        if (!settings.glow.get() || !path.visible()) return;
        int tint = settings.tint.get();
        int hot = Colors.lerp(tint, 0xFFFFFFFF, .74f);
        double baseWidth = .016 * settings.width.get();
        float strength = settings.glowStrength.get();
        double phase = now % 1_800_000_000L / 1_800_000_000.0 * Math.TAU;
        double flow = flowDistance(path, now, 11.0);
        String style = settings.style.get();
        int steps = path.points.size() - 1;
        for (int i = 0; i < steps; i++) {
            Vec3d a = path.points.get(i), b = path.points.get(i + 1);
            double from = path.distances.get(i), to = path.distances.get(i + 1);
            double mid = (from + to) * .5;
            float tone = (float) (1 - from / Math.max(path.length, .0001));
            float gradient = .7f + .3f * tone;
            float pulse = switch (style) {
                case "Импульс" -> .66f + .34f * (float) Math.cos(i * .48 - phase);
                case "Созвездие" -> .76f + .24f * (float) Math.sin(i * .9 - phase);
                default -> 1f;
            };
            float boost = flow >= 0 ? (float) Math.exp(-((mid - flow) * (mid - flow)) / 1.7) : 0f;
            if (style.equals("Штрих")) {
                int pieces = Math.max(1, (int) Math.ceil(a.distanceTo(b) / .4));
                for (int j = 0; j < pieces; j++) {
                    double pieceMid = from + (to - from) * (j + .5) / pieces;
                    float pieceBoost = flow >= 0 ? (float) Math.exp(-((pieceMid - flow) * (pieceMid - flow)) / 1.7) : 0f;
                    emit(batch, a.lerp(b, j / (double) pieces), a.lerp(b, (j + .63) / pieces), baseWidth,
                            gradient * (1f + 1.9f * pieceBoost) * strength, tint, hot);
                }
            } else {
                emit(batch, a, b, baseWidth, gradient * pulse * (1f + 1.9f * boost) * strength, tint, hot);
            }
        }
        if (path.finished && settings.impact.get() && path.hitBlockPos != null)
            PredictionBlockGlow.glow(batch, path.hitBlockPos, tint, hot, strength, now);
    }

    private static void emit(WorldDecor batch, Vec3d a, Vec3d b, double baseWidth, float intensity, int tint, int hot) {
        float k = Math.clamp(intensity, 0f, 3.2f);
        double spread = Math.sqrt(k);
        batch.line(a, b, baseWidth * 7.6 * spread, Colors.fade(tint, .07f * k));
        batch.line(a, b, baseWidth * 3.3 * spread, Colors.fade(tint, .17f * k));
        batch.line(a, b, baseWidth * 1.12, Colors.fade(hot, .82f * Math.min(1.3f, k)));
    }

    static void drawSoft(Path path, WorldDecor batch, VertexConsumer out, long now) {
        var settings = ModuleManager.PROJECTILE_PREVIEW;
        if (!settings.glow.get() || !path.visible()) return;
        int tint = settings.tint.get();
        int white = Colors.lerp(tint, 0xFFFFFFFF, .84f);
        double baseWidth = .016 * settings.width.get();
        float strength = settings.glowStrength.get();

        Vec3d start = path.points.getFirst();
        float breath = .86f + .14f * (float) Math.sin(now / 260_000_000.0);
        double startSize = baseWidth * (12.0 + 3.0 * settings.width.get()) * strength;
        Render3D.halo(out, batch.matrix(), start, batch.right(), batch.up(), startSize, Colors.fade(tint, .5f * breath));
        Render3D.halo(out, batch.matrix(), start, batch.right(), batch.up(), startSize * .42, Colors.fade(white, .62f * breath));
        Render3D.sprite(out, batch.matrix(), start, batch.right(), batch.up(), startSize * .5, now / 1_900_000_000.0, 4,
                Colors.fade(white, .55f * breath));

        Vec3d end = path.points.getLast();
        if (path.finished) {
            float pulse = .78f + .22f * (float) Math.sin(now / 150_000_000.0);
            int impactTint = path.hitEntity ? 0xFFFFCB79 : tint;
            double endSize = baseWidth * 12.5 * strength * pulse;
            Render3D.halo(out, batch.matrix(), end, batch.right(), batch.up(), endSize, Colors.fade(impactTint, .42f));
            Render3D.halo(out, batch.matrix(), end, batch.right(), batch.up(), endSize * .38, Colors.fade(white, .64f * pulse));
            if (settings.impact.get()) {
                Render3D.ring(out, batch.matrix(), end, baseWidth * 8.5 * pulse, baseWidth * 5.5, Colors.fade(impactTint, .5f));
                Render3D.sprite(out, batch.matrix(), end, batch.right(), batch.up(), endSize * .46, -now / 1_300_000_000.0, 4,
                        Colors.fade(white, .58f * pulse));
            }
        } else {
            Render3D.halo(out, batch.matrix(), end, batch.right(), batch.up(), baseWidth * 6.5 * strength, Colors.fade(tint, .3f));
        }

        if (path.finished && settings.impact.get() && path.hitBlockPos != null)
            PredictionBlockGlow.soft(out, batch.matrix(), batch.camera(), batch.right(), batch.up(),
                    path.hitBlockPos, tint, strength, now);

        if (settings.style.is("Созвездие")) {
            for (int i = 1; i < path.points.size(); i += 2)
                Render3D.halo(out, batch.matrix(), path.points.get(i), batch.right(), batch.up(),
                        baseWidth * 7.4 * strength, Colors.fade(tint, .4f));
        }

        if (settings.flow.get()) {
            double flow = flowDistance(path, now, 11.0);
            if (flow >= 0) {
                Vec3d head = sample(path, flow);
                double radius = baseWidth * 11.5 * strength;
                Render3D.halo(out, batch.matrix(), head, batch.right(), batch.up(), radius, Colors.fade(tint, .5f));
                Render3D.halo(out, batch.matrix(), head, batch.right(), batch.up(), radius * .36, Colors.fade(white, .86f));
                Render3D.sprite(out, batch.matrix(), head, batch.right(), batch.up(), radius * .52, now / 900_000_000.0, 4,
                        Colors.fade(white, .76f));
                for (int i = 1; i <= 8; i++) {
                    double back = flow - i * .24;
                    if (back < 0) break;
                    float fade = 1f - i / 9f;
                    Render3D.halo(out, batch.matrix(), sample(path, back), batch.right(), batch.up(),
                            radius * (.8f - i * .072f) * fade, Colors.fade(tint, .4f * fade));
                }
            }
        }
    }

    private static double flowDistance(Path path, long now, double speed) {
        if (!ModuleManager.PROJECTILE_PREVIEW.flow.get() || path.length <= .05) return -1;
        double span = path.length + 4.0;
        long cycle = (long) (span / speed * 1e9);
        if (cycle <= 0) return -1;
        double travelled = Math.floorMod(now, cycle) / 1e9 * speed;
        return travelled <= path.length ? travelled : -1;
    }

    private static Vec3d sample(Path path, double distance) {
        if (distance <= 0) return path.points.getFirst();
        if (distance >= path.length) return path.points.getLast();
        int low = 0, high = path.distances.size() - 1;
        while (low + 1 < high) {
            int mid = (low + high) >>> 1;
            if (path.distances.get(mid) <= distance) low = mid;
            else high = mid;
        }
        double span = path.distances.get(high) - path.distances.get(low);
        double t = span <= 1e-9 ? 0 : (distance - path.distances.get(low)) / span;
        return path.points.get(low).lerp(path.points.get(high), t);
    }
}
