package com.somevisuals.client.render;

import com.somevisuals.client.module.ModuleManager;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.client.network.OtherClientPlayerEntity;
import net.minecraft.util.hit.HitResult;
import net.minecraft.world.RaycastContext;

public final class FakePlayer {
    private static FrozenPlayerSnapshot snapshot;
    private static ClientWorld world;
    private static OtherClientPlayerEntity dummy;

    private FakePlayer() {}

    public static void capture() {
        var client = MinecraftClient.getInstance();
        if (client.world == null || client.player == null) return;
        world = client.world;
        var player = client.player;
        dummy = new OtherClientPlayerEntity(world, new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "FakePlayer")) {
            @Override public net.minecraft.entity.player.SkinTextures getSkin() { return player.getSkin(); }
        };
        dummy.setPosition(player.getEntityPos());
        dummy.setYaw(player.getYaw());
        dummy.setBodyYaw(player.bodyYaw);
        dummy.setHeadYaw(player.headYaw);
        dummy.setPitch(player.getPitch());
        dummy.setHealth(Math.min(dummy.getMaxHealth(), ModuleManager.FAKE_HP.get()));
        snapshot = new FrozenPlayerSnapshot(client, dummy);
    }

    public static void clear() {
        world = null;
        snapshot = null;
        dummy = null;
    }

    public static boolean hit(MinecraftClient client) {
        var player = client.player;
        if (!isAimedAt(client)) return false;
        com.somevisuals.client.hud.HudManager.onAttack(player, dummy);
        TargetEspRenderer.onAttack(client, player, dummy);
        var particles = ModuleManager.PARTICLES;
        if (particles.active() && particles.hits.get()) Sparks.spawn(dummy.getBoundingBox().getCenter(), particles.count.get().intValue(), false);
        dummy.setHealth(dummy.getHealth() - ModuleManager.FAKE_DAMAGE.get());
        if (!dummy.isAlive()) {
            PlayerKillEffects.spawn(dummy);
            snapshot = null;
        }
        return true;
    }

    public static boolean isAimedAt(MinecraftClient client) {
        var player = client.player;
        if (!ModuleManager.FAKE_PLAYER.isEnabled() || player == null || dummy == null || client.world != world || !dummy.isAlive()) return false;
        var eye = player.getEyePos();
        var end = eye.add(player.getRotationVec(1).multiply(player.getEntityInteractionRange()));
        if (dummy.getBoundingBox().contains(eye)) return false;
        var hit = dummy.getBoundingBox().raycast(eye, end);
        if (hit.isEmpty()) return false;
        double distance = eye.squaredDistanceTo(hit.get());
        if (client.crosshairTarget != null && client.crosshairTarget.getType() != HitResult.Type.MISS
                && eye.squaredDistanceTo(client.crosshairTarget.getPos()) <= distance) return false;
        return world.raycast(new RaycastContext(eye, hit.get(), RaycastContext.ShapeType.COLLIDER,
                RaycastContext.FluidHandling.NONE, player)).getType() == HitResult.Type.MISS;
    }

    static void draw(WorldRenderContext context) {
        var client = context.gameRenderer().getClient();
        if (client.world != world || !ModuleManager.FAKE_PLAYER.isEnabled()) clear();
        if (!ModuleManager.FAKE_PLAYER.isEnabled() || client.player == null) return;
        if (dummy == null) capture();
        if (snapshot == null) return;
        var relative = snapshot.position.subtract(context.worldState().cameraRenderState.pos);
        if (relative.lengthSquared() < 1 || relative.lengthSquared() > 4096) return;
        snapshot.render(context.matrices(), client.getBufferBuilders().getEntityVertexConsumers(), relative, 0, 0xFFFFFFFF, 0, 0);
        var consumers = client.getBufferBuilders().getEntityVertexConsumers();
        var font = client.textRenderer;
        String label = String.format(java.util.Locale.ROOT, "Fake Player · %.0f HP", dummy.getHealth());
        var pose = new org.joml.Matrix4f(context.matrices().peek().getPositionMatrix())
                .translate((float) relative.x, (float) relative.y + 2.12f, (float) relative.z)
                .rotate(context.worldState().cameraRenderState.orientation).scale(.024f, -.024f, .024f);
        font.draw(label, -font.getWidth(label) / 2f, 0, 0xFFFFFFFF, true, pose, consumers,
                net.minecraft.client.font.TextRenderer.TextLayerType.NORMAL, 0x55000000, 0xF000F0);
        consumers.draw();
    }
}
