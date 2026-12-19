package com.somevisuals.client.render;

import com.somevisuals.client.module.ModuleManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.item.BowItem;
import net.minecraft.item.Items;
import net.minecraft.util.hit.HitResult;
import net.minecraft.block.ShapeContext;
import net.minecraft.entity.projectile.ProjectileUtil;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import com.somevisuals.client.util.Colors;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

final class ProjectilePreview {
    private ProjectilePreview() {}

    static void draw(MinecraftClient client, WorldDecor batch, float delta) {
        var settings = ModuleManager.PROJECTILE_PREVIEW;
        var player = client.player;
        if (!settings.active() || player == null || client.world == null || player.isSpectator()) return;

        boolean bow = settings.bow.get() && player.isUsingItem() && player.getActiveItem().isOf(Items.BOW);
        boolean pearl = settings.pearl.get() && !player.isUsingItem() && (player.getMainHandStack().isOf(Items.ENDER_PEARL)
                || player.getMainHandStack().isEmpty() && player.getOffHandStack().isOf(Items.ENDER_PEARL));
        if (!bow && !pearl) return;
        float speed = bow ? BowItem.getPullProgress(player.getItemUseTime()) * 3 : 1.5f;
        if (speed < .3f) return;

        Vec3d position = player.getLerpedPos(delta).add(0, player.getEyePos().y - player.getEntityPos().y - .1, 0);
        Vec3d motion = player.getVelocity();
        Vec3d velocity = player.getRotationVec(delta).multiply(speed).add(motion.x, player.isOnGround() ? 0 : motion.y, motion.z);
        int color = settings.tint.get();
        for (int i = 0; i < (pearl ? 90 : 56); i++) {
            if (pearl) {
                double drag = client.world.getFluidState(BlockPos.ofFloored(position)).isIn(net.minecraft.registry.tag.FluidTags.WATER) ? .8 : .99;
                velocity = velocity.add(0, -.03, 0).multiply(drag);
            }
            Vec3d next = position.add(velocity);
            if (!client.world.isChunkLoaded(BlockPos.ofFloored(next))) break;
            var hit = client.world.raycast(new RaycastContext(position, next, RaycastContext.ShapeType.COLLIDER,
                    RaycastContext.FluidHandling.NONE, player));
            boolean blocked = hit.getType() != HitResult.Type.MISS;
            if (blocked) next = hit.getPos();
            EntityHitResult entityHit = pearl ? ProjectileUtil.getEntityCollision(client.world, player, position, next,
                    new Box(position, next).expand(1), entity -> entity.canBeHitByProjectile() && !entity.isSpectator()
                            && !player.isConnectedThroughVehicle(entity), .15f) : null;
            if (entityHit != null) {
                var entity = entityHit.getEntity();
                if (entity.isInvisible() || !player.canSee(entity)) break;
                next = entityHit.getPos();
                Vec3d offset = entity.getLerpedPos(delta).subtract(entity.getEntityPos()).subtract(batch.camera());
                var box = entity.getBoundingBox().offset(offset).expand(.035);
                outline(batch, box, 0xFFFFCB79);
            }
            Vec3d start = position.subtract(batch.camera());
            Vec3d end = next.subtract(batch.camera());
            if (i == 0) start = start.add(end.subtract(start).multiply(.22));
            if (pearl) {
                batch.line(start, end, .023, Colors.lerp(color, 0xFFFFFFFF, .45f));
            } else batch.line(start, end, .018, color);
            if (blocked || entityHit != null) {
                if (pearl && entityHit == null) {
                    var block = hit.getBlockPos();
                    var sight = client.world.raycast(new RaycastContext(player.getEyePos(), hit.getPos(),
                            RaycastContext.ShapeType.COLLIDER, RaycastContext.FluidHandling.NONE, player));
                    if (sight.getType() == HitResult.Type.MISS || sight.getBlockPos().equals(block)) {
                        Vec3d origin = Vec3d.of(block).subtract(batch.camera());
                        for (var box : client.world.getBlockState(block).getOutlineShape(client.world, block, ShapeContext.of(player)).getBoundingBoxes())
                            outline(batch, box.offset(origin).expand(.018), color);
                    }
                }
                batch.particle(end.subtract(velocity.normalize().multiply(.035)), .1, "Пузырь", color);
                break;
            }
            position = next;
            if (!pearl) velocity = velocity.multiply(.99).add(0, -.05, 0);
        }
    }

    private static void outline(WorldDecor batch, Box box, int color) {
        Vec3d[] corners = new Vec3d[8];
        for (int i = 0; i < 8; i++) corners[i] = new Vec3d((i & 1) == 0 ? box.minX : box.maxX,
                (i & 2) == 0 ? box.minY : box.maxY, (i & 4) == 0 ? box.minZ : box.maxZ);
        for (int axis = 1; axis <= 4; axis <<= 1) for (int i = 0; i < 8; i++) {
            if ((i & axis) != 0) continue;
            batch.line(corners[i], corners[i | axis], .018, Colors.lerp(color, 0xFFFFFFFF, .24f));
        }
    }
}
