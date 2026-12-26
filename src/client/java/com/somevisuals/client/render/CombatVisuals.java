package com.somevisuals.client.render;

import com.mojang.blaze3d.pipeline.BlendFunction;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.somevisuals.client.mixin.BreakingProgressAccessor;
import com.somevisuals.client.util.Colors;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.block.Blocks;
import net.minecraft.block.RespawnAnchorBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.render.Tessellator;
import net.minecraft.client.render.VertexFormats;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.decoration.EndCrystalEntity;
import net.minecraft.entity.TntEntity;
import net.minecraft.entity.projectile.ArrowEntity;
import net.minecraft.entity.projectile.SpectralArrowEntity;
import com.somevisuals.client.mixin.ProjectileGroundAccess;
import net.minecraft.entity.projectile.thrown.EnderPearlEntity;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static com.somevisuals.client.module.ModuleManager.*;

final class CombatVisuals {
    private static final long POPUP_LIFE = 1_120_000_000L;
    private static final int RANGE = 32;
    private static final net.minecraft.client.render.RenderLayer LAYER = WorldEffects.layer("combat_visuals", BlendFunction.TRANSLUCENT);
    private static final List<Popup> popups = new ArrayList<>();
    private static Map<LivingEntity, Float> health = new IdentityHashMap<>();
    private static Map<LivingEntity, Float> nextHealth = new IdentityHashMap<>();
    private static final List<BlockPos> anchors = new ArrayList<>();
    private static final List<PearlPath> pearls = new ArrayList<>();
    private static ClientWorld world;
    private static BlockPos scanCenter, previousBlock;
    private static int scanSlice;
    private static Vec3d position;
    private static long previousFrame;

    private CombatVisuals() {}

    static void tick(MinecraftClient client) {
        if (world != client.world) {
            world = client.world;
            health.clear();
            popups.clear();
            pearls.clear();
            anchors.clear();
            scanCenter = previousBlock = null;
        }
        if (world == null || client.player == null || client.isPaused()) return;
        long now = System.nanoTime();
        popups.removeIf(p -> now - p.start >= POPUP_LIFE || p.entity.isInvisible());
        if (!DAMAGE_POPUPS.active()) popups.clear();
        nextHealth.clear();
        pearls.clear();
        if (DAMAGE_POPUPS.active() || ENEMY_PEARL.active()) for (var entity : VisualCulling.nearby(world, client.player, RANGE)) {
            if (entity == client.player || entity.isInvisible() || entity.squaredDistanceTo(client.player) > RANGE * RANGE) continue;
            if (DAMAGE_POPUPS.active() && entity instanceof LivingEntity living && !living.isSpectator()) {
                float hp = Math.max(0, living.getHealth());
                Float old = health.get(living);
                nextHealth.put(living, hp);
                if (old != null && old - hp > .049f && client.player.canSee(living)) {
                    if (popups.size() >= 64) popups.removeFirst();
                    double angle = Math.random() * Math.PI * 2;
                    Vec3d drift = new Vec3d(Math.cos(angle) * .35, .85, Math.sin(angle) * .35);
                    popups.add(new Popup(living, living.getEntityPos().add(0, living.getHeight() + .18, 0), drift,
                            String.format(Locale.ROOT, "-%.1f", old - hp), old - hp >= 6, now));
                }
            }
            if (ENEMY_PEARL.active() && pearls.size() < 12 && entity instanceof EnderPearlEntity pearl
                    && pearl.getOwner() != client.player && client.player.canSee(pearl)) {
                pearls.add(predict(client, pearl));
            }
        }
        var previousHealth = health;
        health = nextHealth;
        nextHealth = previousHealth;
        nextHealth.clear();
        scanAnchors(client);
    }

    private static PearlPath predict(MinecraftClient client, EnderPearlEntity pearl) {
        var points = new ArrayList<Vec3d>();
        Vec3d at = pearl.getEntityPos(), velocity = pearl.getVelocity();
        points.add(at);
        float impact = -1;
        BlockPos hitBlock = null;
        for (int i = 0; i < 75; i++) {
            Vec3d next = at.add(velocity);
            if (!world.isChunkLoaded(BlockPos.ofFloored(next))) break;
            var hit = world.raycast(new RaycastContext(at, next, RaycastContext.ShapeType.COLLIDER,
                    RaycastContext.FluidHandling.NONE, pearl));
            if (hit.getType() != HitResult.Type.MISS) {
                points.add(hit.getPos());
                if (hit.getType() == HitResult.Type.BLOCK) hitBlock = hit.getBlockPos();
                impact = (float) ((i + Math.min(1, at.distanceTo(hit.getPos()) / Math.max(.0001, velocity.length()))) / 20);
                break;
            }
            if (next.squaredDistanceTo(client.player.getEntityPos()) > 80 * 80) break;
            points.add(next);
            at = next;
            velocity = velocity.multiply(.99).add(0, -.03, 0);
        }
        return new PearlPath(pearl, points, impact, hitBlock);
    }

    private static void scanAnchors(MinecraftClient client) {
        if (!EXPLOSION_RADIUS.active()) {
            anchors.clear();
            scanCenter = null;
            return;
        }
        BlockPos center = client.player.getBlockPos();
        if (scanCenter == null || scanCenter.getSquaredDistance(center) > 64) {
            scanCenter = center;
            scanSlice = 0;
            anchors.removeIf(p -> p.getSquaredDistance(center) > RANGE * RANGE);
        }
        int x = scanCenter.getX() - RANGE + scanSlice++;
        if (scanSlice > 2 * RANGE) scanSlice = 0;
        anchors.removeIf(p -> p.getX() == x);
        var cursor = new BlockPos.Mutable();
        for (int z = scanCenter.getZ() - RANGE; z <= scanCenter.getZ() + RANGE; z++) {
            for (int y = scanCenter.getY() - RANGE; y <= scanCenter.getY() + RANGE; y++) {
                cursor.set(x, y, z);
                if (cursor.getSquaredDistance(scanCenter) <= RANGE * RANGE && world.isChunkLoaded(cursor)
                        && chargedAnchor(cursor)) anchors.add(cursor.toImmutable());
            }
        }
    }

    private static boolean chargedAnchor(BlockPos pos) {
        var state = world.getBlockState(pos);
        return state.isOf(Blocks.RESPAWN_ANCHOR) && state.get(RespawnAnchorBlock.CHARGES) > 0;
    }

    static void draw(WorldRenderContext context) {
        var client = context.gameRenderer().getClient();
        if (world == null || world != client.world || client.player == null) return;
        if (!DAMAGE_POPUPS.active() && !ENEMY_PEARL.active() && !EXPLOSION_RADIUS.active() && !BLOCK_HIGHLIGHT.active()
                && !ARROW_NAMETAG.isEnabled() && !TNT_TIMER.isEnabled() && !HIT_RANGE.isEnabled()) {
            previousBlock = null;
            return;
        }
        long now = System.nanoTime();
        float delta = client.getRenderTickCounter().getTickProgress(false);
        var camera = context.worldState().cameraRenderState;
        var rotation = camera.orientation;
        Matrix4f matrix = context.matrices().peek().getPositionMatrix();
        var buffer = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        var batch = new WorldDecor(buffer, matrix, camera.pos, WorldDecor.axis(new Vector3f(1, 0, 0).rotate(rotation)),
                WorldDecor.axis(new Vector3f(0, 1, 0).rotate(rotation)));
        List<Label> labels = new ArrayList<>();
        if (DAMAGE_POPUPS.active()) for (var popup : popups) {
            float t = (now - popup.start) / (float) POPUP_LIFE;
            if (t >= 1 || popup.entity.isInvisible() || !client.player.canSee(popup.entity)) continue;
            float opacity = Math.min(1, t * 14) * (1 - t) * (1 - t);
            int color = Colors.fade(popup.heavy ? DAMAGE_POPUPS.heavy.get() : DAMAGE_POPUPS.tint.get(), opacity);
            labels.add(new Label(popup.position.add(popup.drift.multiply(1 - (1 - t) * (1 - t))), popup.text, color));
        }
        if (ENEMY_PEARL.active()) drawPearls(client, batch, delta, labels);
        if (EXPLOSION_RADIUS.active()) drawExplosions(client, batch, delta);
        if (HIT_RANGE.isEnabled() && !client.player.isSpectator()) {
            var target = client.crosshairTarget;
            boolean inRange = target instanceof net.minecraft.util.hit.EntityHitResult hit
                    && !hit.getEntity().isInvisible() && client.player.canSee(hit.getEntity());
            ring(batch, client.player.getLerpedPos(delta).subtract(camera.pos).add(0, .02, 0),
                    client.player.getEntityInteractionRange(), .045, inRange ? 0xAA68ED9B : 0xAAC6D5E5);
        }
        if (ARROW_NAMETAG.isEnabled() || TNT_TIMER.isEnabled()) {
            for (var entity : VisualCulling.nearby(world, client.player, RANGE)) {
                if (entity.isInvisible() || entity.squaredDistanceTo(client.player) > RANGE * RANGE
                        || VisualCulling.outside(entity.getBoundingBox().expand(2))) continue;
                String text;
                if (TNT_TIMER.isEnabled() && entity instanceof TntEntity tnt) {
                    text = String.format(Locale.ROOT, "%.1f s", Math.max(0, tnt.getFuse() - delta) / 20f);
                } else if (ARROW_NAMETAG.isEnabled() && (entity instanceof ArrowEntity || entity instanceof SpectralArrowEntity)
                        && ((ProjectileGroundAccess) entity).somevisuals$isInGround()) {
                    text = (entity instanceof SpectralArrowEntity ? net.minecraft.item.Items.SPECTRAL_ARROW : net.minecraft.item.Items.ARROW)
                            .getDefaultStack().getName().getString();
                } else continue;
                if (client.player.canSee(entity)) {
                    labels.add(new Label(entity.getLerpedPos(delta).add(0, entity.getHeight() + .18, 0), text, 0xFFE9EAF1));
                }
            }
        }
        boolean shader = BLOCK_HIGHLIGHT.mode.is("Shader");
        if (!shader) drawHighlight(client, context, batch, now);
        var mesh = buffer.endNullable();
        if (mesh != null) LAYER.draw(mesh);
        if (shader && BLOCK_HIGHLIGHT.active()) {
            var glow = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
            drawHighlight(client, context, new WorldDecor(glow, matrix, camera.pos, batch.right(), batch.up()), now);
            var glowing = glow.endNullable();
            if (glowing != null) ShaderOutline.layer().draw(glowing);
        }
        if (ENEMY_PEARL.active()) drawPearlGlow(client, matrix, camera.pos, delta, now, batch.right(), batch.up());
        if (labels.isEmpty()) return;
        var consumers = client.getBufferBuilders().getEntityVertexConsumers();
        for (var label : labels) {
            if ((label.color >>> 24) < 8) continue;
            Vec3d relative = label.position.subtract(camera.pos);
            Matrix4f pose = new Matrix4f(matrix).translate((float) relative.x, (float) relative.y, (float) relative.z)
                    .rotate(rotation).scale(.024f, -.024f, .024f);
            client.textRenderer.draw(label.text, -client.textRenderer.getWidth(label.text) / 2f, 0, label.color,
                    true, pose, consumers, TextRenderer.TextLayerType.NORMAL, 0, 0xF000F0);
        }
        consumers.draw();
    }

    private static void drawPearlGlow(MinecraftClient client, Matrix4f matrix, Vec3d camera, float delta, long now,
                                      Vec3d axisRight, Vec3d axisUp) {
        var settings = ENEMY_PEARL;
        if (!settings.glow.get() || pearls.isEmpty()) return;
        int tint = settings.tint.get();
        int hot = Colors.lerp(tint, 0xFFFFFFFF, .74f);
        int white = Colors.lerp(tint, 0xFFFFFFFF, .84f);
        float strength = settings.glowStrength.get();
        double baseWidth = .021;
        List<GlowPath> visible = new ArrayList<>();
        for (var path : pearls) {
            if (path.pearl.isRemoved() || path.pearl.isInvisible() || !client.player.canSee(path.pearl)) continue;
            List<Vec3d> points = new ArrayList<>();
            points.add(path.pearl.getLerpedPos(delta).subtract(camera));
            for (int i = 1; i < path.points.size(); i++) points.add(path.points.get(i).subtract(camera));
            double[] walked = new double[points.size()];
            for (int i = 1; i < points.size(); i++)
                walked[i] = walked[i - 1] + points.get(i).distanceTo(points.get(i - 1));
            double length = walked[walked.length - 1];
            double flow = -1;
            if (settings.flow.get() && length > .05) {
                double speed = 12.5;
                long cycle = (long) ((length + 3.5) / speed * 1e9);
                if (cycle > 0) {
                    double travelled = Math.floorMod(now, cycle) / 1e9 * speed;
                    if (travelled <= length) flow = travelled;
                }
            }
            visible.add(new GlowPath(path, points, walked, length, flow));
        }
        if (visible.isEmpty()) return;

        var glowBuffer = Tessellator.getInstance().begin(VertexFormat.DrawMode.QUADS, VertexFormats.POSITION_COLOR);
        var glow = new WorldDecor(glowBuffer, matrix, camera, axisRight, axisUp);
        for (var view : visible) {
            List<Vec3d> points = view.points;
            for (int i = 0; i + 1 < points.size(); i++) {
                Vec3d a = points.get(i), b = points.get(i + 1);
                double from = view.walked[i], to = view.walked[i + 1], mid = (from + to) * .5;
                float tone = (float) (1 - from / Math.max(view.length, .0001));
                float boost = view.flow >= 0 ? (float) Math.exp(-((mid - view.flow) * (mid - view.flow)) / 1.7) : 0f;
                float k = Math.clamp((.68f + .32f * tone) * (1f + 1.9f * boost) * strength, 0f, 3.2f);
                double spread = Math.sqrt(k);
                glow.line(a, b, baseWidth * 7.6 * spread, Colors.fade(tint, .07f * k));
                glow.line(a, b, baseWidth * 3.3 * spread, Colors.fade(tint, .17f * k));
                glow.line(a, b, baseWidth * 1.12, Colors.fade(hot, .82f * Math.min(1.3f, k)));
            }
            if (view.path.impact >= 0 && view.path.block != null)
                PredictionBlockGlow.glow(glow, view.path.block, tint, hot, strength, now);
        }
        var glowMesh = glowBuffer.endNullable();
        if (glowMesh != null) WorldEffects.GLOW.draw(glowMesh);

        var softLayer = Render3D.radialGlowLayer();
        var soft = Tessellator.getInstance().begin(softLayer.getDrawMode(), softLayer.getVertexFormat());
        for (var view : visible) {
            List<Vec3d> points = view.points;
            Vec3d head = points.getFirst();
            float breath = .86f + .14f * (float) Math.sin(now / 240_000_000.0);
            double headSize = baseWidth * 12.0 * strength;
            Render3D.halo(soft, matrix, head, axisRight, axisUp, headSize, Colors.fade(tint, .52f * breath));
            Render3D.halo(soft, matrix, head, axisRight, axisUp, headSize * .42, Colors.fade(white, .66f * breath));
            Render3D.sprite(soft, matrix, head, axisRight, axisUp, headSize * .5, now / 1_700_000_000.0, 4,
                    Colors.fade(white, .58f * breath));
            if (view.path.impact >= 0) {
                Vec3d hit = points.getLast();
                float pulse = .78f + .22f * (float) Math.sin(now / 150_000_000.0);
                Render3D.halo(soft, matrix, hit, axisRight, axisUp, headSize * pulse, Colors.fade(tint, .42f));
                Render3D.ring(soft, matrix, hit, .27 * pulse, .08, Colors.fade(tint, .5f));
                if (view.path.block != null)
                    PredictionBlockGlow.soft(soft, matrix, camera, axisRight, axisUp, view.path.block, tint, strength, now);
            }
            if (view.flow >= 0) {
                double radius = baseWidth * 11.0 * strength;
                Vec3d bead = samplePearl(points, view.walked, view.length, view.flow);
                Render3D.halo(soft, matrix, bead, axisRight, axisUp, radius, Colors.fade(tint, .5f));
                Render3D.halo(soft, matrix, bead, axisRight, axisUp, radius * .36, Colors.fade(0xFFFFFFFF, .86f));
                Render3D.sprite(soft, matrix, bead, axisRight, axisUp, radius * .52, now / 900_000_000.0, 4,
                        Colors.fade(0xFFFFFFFF, .76f));
                for (int i = 1; i <= 8; i++) {
                    double back = view.flow - i * .24;
                    if (back < 0) break;
                    float fade = 1f - i / 9f;
                    Render3D.halo(soft, matrix, samplePearl(points, view.walked, view.length, back), axisRight, axisUp,
                            radius * (.8f - i * .072f) * fade, Colors.fade(tint, .4f * fade));
                }
            }
        }
        var softMesh = soft.endNullable();
        if (softMesh != null) softLayer.draw(softMesh);
    }

    private static Vec3d samplePearl(List<Vec3d> points, double[] walked, double length, double distance) {
        if (distance <= 0) return points.getFirst();
        if (distance >= length) return points.getLast();
        int low = 0, high = points.size() - 1;
        while (low + 1 < high) {
            int mid = (low + high) >>> 1;
            if (walked[mid] <= distance) low = mid;
            else high = mid;
        }
        double span = walked[high] - walked[low];
        double t = span <= 1e-9 ? 0 : (distance - walked[low]) / span;
        return points.get(low).lerp(points.get(high), t);
    }

    private static void drawPearls(MinecraftClient client, WorldDecor batch, float delta, List<Label> labels) {
        int color = ENEMY_PEARL.tint.get();
        for (var path : pearls) {
            if (path.pearl.isRemoved() || path.pearl.isInvisible() || !client.player.canSee(path.pearl)) continue;
            Vec3d old = path.pearl.getLerpedPos(delta).subtract(batch.camera());
            for (int i = 1; i < path.points.size(); i++) {
                Vec3d current = path.points.get(i).subtract(batch.camera());
                batch.line(old, current, .021, color);
                old = current;
            }
            if (path.impact >= 0) {
                Vec3d hit = path.points.getLast();
                ring(batch, hit.subtract(batch.camera()).add(0, .04, 0), .27, .08, color);
                labels.add(new Label(hit.add(0, .32, 0), String.format(Locale.ROOT, "%.1f s", path.impact), color));
                if (path.block != null) PredictionBlockGlow.base(batch, path.block, color, .007);
            }
        }
    }

    private static void drawExplosions(MinecraftClient client, WorldDecor batch, float delta) {
        int color = EXPLOSION_RADIUS.tint.get();
        for (var entity : VisualCulling.nearby(world, client.player, RANGE)) {
            if (entity instanceof EndCrystalEntity && !entity.isInvisible() && entity.squaredDistanceTo(client.player) <= RANGE * RANGE
                    && !VisualCulling.outside(entity.getBoundingBox().expand(8))
                    && client.player.canSee(entity)) ring(batch, entity.getLerpedPos(delta).subtract(batch.camera()).add(0, .06, 0), 6, .24, color);
        }
        for (var anchor : anchors) {
            Vec3d center = Vec3d.ofCenter(anchor);
            if (center.squaredDistanceTo(client.player.getEntityPos()) > RANGE * RANGE || !chargedAnchor(anchor)) continue;
            if (VisualCulling.outside(new net.minecraft.util.math.Box(anchor).expand(7))) continue;
            var hit = world.raycast(new RaycastContext(client.player.getEyePos(), center, RaycastContext.ShapeType.OUTLINE,
                    RaycastContext.FluidHandling.NONE, client.player));
            if (hit.getBlockPos().equals(anchor)) ring(batch, center.subtract(batch.camera()).add(0, .52, 0), 5, .22, color);
        }
    }

    private static void ring(WorldDecor batch, Vec3d center, double radius, double width, int color) {
        int edge = Colors.fade(color, 0);
        for (int i = 0; i < 64; i++) {
            double a = i * Math.PI / 32, b = (i + 1) * Math.PI / 32;
            Vec3d u = new Vec3d(Math.cos(a), 0, Math.sin(a)), v = new Vec3d(Math.cos(b), 0, Math.sin(b));
            batch.vertex(center.add(u.multiply(radius - width)), edge);
            batch.vertex(center.add(v.multiply(radius - width)), edge);
            batch.vertex(center.add(v.multiply(radius)), color);
            batch.vertex(center.add(u.multiply(radius)), color);
            batch.vertex(center.add(u.multiply(radius)), color);
            batch.vertex(center.add(v.multiply(radius)), color);
            batch.vertex(center.add(v.multiply(radius + width)), edge);
            batch.vertex(center.add(u.multiply(radius + width)), edge);
        }
    }

    private static void drawHighlight(MinecraftClient client, WorldRenderContext context, WorldDecor batch, long now) {
        var outline = context.worldState().outlineRenderState;
        if (!BLOCK_HIGHLIGHT.active() || outline == null || outline.shape().isEmpty()) {
            previousBlock = null;
            return;
        }
        BlockPos block = outline.pos();
        Vec3d exact = new Vec3d(block.getX(), block.getY(), block.getZ());
        double dt = Math.clamp((now - previousFrame) / 1e9, 0, .05);
        previousFrame = now;
        if (previousBlock == null || previousBlock.getSquaredDistance(block) > 9) position = exact;
        else position = position.add(exact.subtract(position).multiply(1 - Math.exp(-dt * 23)));
        previousBlock = block;
        Vec3d origin = position.subtract(batch.camera());
        int color = BLOCK_HIGHLIGHT.tint.get();
        double width = .005 * BLOCK_HIGHLIGHT.width.get();
        if (!BLOCK_HIGHLIGHT.mode.is("Fill")) outline.shape().forEachEdge((x1, y1, z1, x2, y2, z2) ->
                batch.line(origin.add(x1, y1, z1), origin.add(x2, y2, z2), width, color));
        float progress = 0;
        if (BLOCK_HIGHLIGHT.progress.get() && client.interactionManager != null && client.interactionManager.isBreakingBlock()) {
            var breaking = (BreakingProgressAccessor) client.interactionManager;
            if (block.equals(breaking.somevisuals$breakingPos())) progress = Math.clamp(breaking.somevisuals$breakingProgress(), 0, 1);
        }
        for (var box : outline.shape().getBoundingBoxes()) {
            var moved = box.offset(origin).expand(.002);
            if (!BLOCK_HIGHLIGHT.mode.is("Outline") && (!BLOCK_HIGHLIGHT.mode.is("Shader") || BLOCK_HIGHLIGHT.shaderFill.get()))
                fillBox(batch, moved.minX, moved.minY, moved.minZ,
                        moved.maxX, moved.maxY, moved.maxZ, Colors.fade(color, BLOCK_HIGHLIGHT.fillAlpha.get()));
            if (progress > 0) fillBox(batch, moved.minX, moved.minY, moved.minZ,
                    moved.maxX, moved.minY + (moved.maxY - moved.minY) * progress, moved.maxZ, Colors.fade(color, .43f));
        }
    }

    private static void fillBox(WorldDecor batch, double x0, double y0, double z0, double x1, double y1, double z1, int color) {
        Vec3d a = new Vec3d(x0, y0, z0), b = new Vec3d(x1, y0, z0), c = new Vec3d(x1, y0, z1), d = new Vec3d(x0, y0, z1);
        Vec3d e = new Vec3d(x0, y1, z0), f = new Vec3d(x1, y1, z0), g = new Vec3d(x1, y1, z1), h = new Vec3d(x0, y1, z1);
        batch.quad(a, b, c, d, color);
        batch.quad(e, f, g, h, color);
        batch.quad(a, b, f, e, color);
        batch.quad(b, c, g, f, color);
        batch.quad(c, d, h, g, color);
        batch.quad(d, a, e, h, color);
    }

    private record Popup(LivingEntity entity, Vec3d position, Vec3d drift, String text, boolean heavy, long start) {}
    private record PearlPath(EnderPearlEntity pearl, List<Vec3d> points, float impact, BlockPos block) {}
    private record GlowPath(PearlPath path, List<Vec3d> points, double[] walked, double length, double flow) {}
    private record Label(Vec3d position, String text, int color) {}
}
