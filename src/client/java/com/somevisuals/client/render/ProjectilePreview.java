package com.somevisuals.client.render;

import com.somevisuals.client.module.ModuleManager;
import com.somevisuals.client.module.visual.Visuals;
import com.somevisuals.client.util.Colors;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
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

final class ProjectilePreview {
    private record Shot(Hand hand, double speed, double gravity, double waterDrag, double lift, int ticks) {}

    private ProjectilePreview() {}

    static void draw(MinecraftClient client, WorldDecor batch, float delta) {
        var settings = ModuleManager.PROJECTILE_PREVIEW;
        var player = client.player;
        if (!settings.active() || player == null || client.world == null || player.isSpectator()) return;
        Shot shot = player.isUsingItem() ? shot(player, player.getActiveHand(), settings) : shot(player, Hand.MAIN_HAND, settings);
        if (shot == null && !player.isUsingItem()) shot = shot(player, Hand.OFF_HAND, settings);
        if (shot == null) return;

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

        Vec3d visual = visibleStart;
        Vec3d handOffset = visibleStart.subtract(position);
        double distance = 0;
        for (int i = 0; i < shot.ticks; i++) {
            Vec3d next = position.add(velocity);
            if (!client.world.isChunkLoaded(BlockPos.ofFloored(next))) break;
            var hit = client.world.raycast(new RaycastContext(position, next, RaycastContext.ShapeType.COLLIDER,
                    RaycastContext.FluidHandling.NONE, player));
            boolean blocked = hit.getType() != HitResult.Type.MISS;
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
            segment(batch, visual.subtract(batch.camera()), visibleEnd.subtract(batch.camera()), settings, i);
            if (finished) {
                if (settings.impact.get()) ParticleGeometry.draw(batch,
                        next.subtract(velocity.normalize().multiply(.04)).subtract(batch.camera()), .15,
                        "Пульс", entityHit == null ? settings.tint.get() : 0xFFFFCB79, 0);
                break;
            }
            visual = visibleEnd;
            position = next;
            double drag = client.world.getFluidState(BlockPos.ofFloored(position)).isIn(FluidTags.WATER) ? shot.waterDrag : .99;
            velocity = velocity.multiply(drag).add(0, -shot.gravity, 0);
        }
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

    private static void segment(WorldDecor batch, Vec3d a, Vec3d b, Visuals.ProjectilePreview settings, int step) {
        int color = settings.tint.get();
        double width = .016 * settings.width.get();
        switch (settings.style.get()) {
            case "Штрих" -> {
                int pieces = Math.max(1, (int) Math.ceil(a.distanceTo(b) / .4));
                for (int j = 0; j < pieces; j++) batch.line(a.lerp(b, j / (double) pieces), a.lerp(b, (j + .63) / pieces), width, color);
            }
            case "Импульс" -> {
                double phase = System.nanoTime() % 1_800_000_000L / 1_800_000_000.0 * Math.TAU;
                int light = Colors.fade(color, .63f + .37f * (float) Math.cos(step * .48 - phase));
                batch.line(a, b, width * 3.1, Colors.fade(light, .22f));
                batch.line(a, b, width, light);
            }
            case "Лента" -> {
                batch.line(a, b, width * 3.4, Colors.fade(color, .28f));
                batch.line(a, b, width * .75, Colors.lerp(color, color | 0xFFFFFF, .48f));
            }
            case "Созвездие" -> {
                batch.line(a, b, width * .55, Colors.fade(color, .6f));
                if (step % 2 == 0) ParticleGeometry.draw(batch, b, width * 3.2, "Северные искры", color, step * .7);
            }
            default -> batch.line(a, b, width, color);
        }
    }
}
