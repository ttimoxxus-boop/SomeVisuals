package com.somevisuals.client.render;

import com.somevisuals.client.gui.Theme;
import com.somevisuals.client.module.ModuleManager;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.client.render.entity.LivingEntityRenderer;
import net.minecraft.client.sound.PositionedSoundInstance;
import net.minecraft.entity.LivingEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.random.Random;

import java.util.LinkedHashMap;

public final class PlayerKillEffects {
    private static final LinkedHashMap<Integer, KillEffectInstance> ACTIVE = new LinkedHashMap<>();
    private static ClientWorld world;
    private static long previous;

    private PlayerKillEffects() {}

    static void register() {
        ClientLifecycleEvents.CLIENT_STARTED.register(FrozenPlayerSnapshot::initialize);
        ClientTickEvents.END_CLIENT_TICK.register(PlayerKillEffects::sync);
        WorldRenderEvents.END_MAIN.register(context -> {
            var client = context.gameRenderer().getClient();
            sync(client);
            if (ACTIVE.isEmpty()) return;
            var consumers = client.getBufferBuilders().getEntityVertexConsumers();
            var camera = context.worldState().cameraRenderState.pos;
            for (var effect : ACTIVE.values()) {
                if (effect.player.position.squaredDistanceTo(camera) <= 2304) {
                    effect.render(context.matrices(), consumers, camera);
                }
            }
        });
    }

    private static void sync(MinecraftClient client) {
        long now = System.nanoTime();
        if (world != client.world || !ModuleManager.KILL_EFFECT.isEnabled()) {
            ACTIVE.clear();
            world = client.world;
        } else if (!client.isPaused() && previous != 0) {
            double delta = (now - previous) / 1e9;
            ACTIVE.values().removeIf(effect -> {
                double oldAge = effect.age;
                effect.update(delta);
                double soundTime = soundTime(effect);
                if (oldAge < soundTime && effect.age >= soundTime && !effect.isFinished()) playSound(client, effect);
                return effect.isFinished();
            });
        }
        previous = now;
    }

    public static boolean spawn(LivingEntity player) {
        var client = MinecraftClient.getInstance();
        var viewer = client.player;
        if (!ModuleManager.KILL_EFFECT.isEnabled() || viewer == null || client.world != player.getEntityWorld()
                || player.isSpectator() || player.isInvisible() || player.squaredDistanceTo(viewer) > 1024
                || (viewer != player && !viewer.canSee(player))) return false;
        sync(client);
        int id = player.getId();
        if (ACTIVE.containsKey(id)) return true;
        if (ACTIVE.size() >= 24) ACTIVE.pollFirstEntry();
        FrozenLivingSnapshot snapshot;
        if (player instanceof AbstractClientPlayerEntity clientPlayer) {
            snapshot = new FrozenPlayerSnapshot(client, clientPlayer);
        } else if (client.getEntityRenderDispatcher().getRenderer(player) instanceof LivingEntityRenderer<?, ?, ?> renderer) {
            snapshot = new FrozenMobSnapshot(player, renderer);
        } else return false;
        var module = ModuleManager.KILL_EFFECT;
        int theme = Theme.accent();
        int color = module.color.get();
        double size = module.size.get() / .85;
        long seed = player.getUuid().getLeastSignificantBits() ^ id;
        double life = module.duration.get();
        KillEffectInstance effect = switch (module.style.get()) {
            case "Frost" -> new FrostEffect(snapshot, color, size, seed, .75 + life);
            case "Soul" -> new SoulEffect(snapshot, color, size, seed);
            case "Vortex" -> new VortexEffect(snapshot, theme, size, seed, .45 + life);
            case "Shatter" -> new ShatterEffect(snapshot, theme, size, seed, .2 + life);
            default -> new LightningEffect(snapshot, theme, size, seed, .3 + life);
        };
        ACTIVE.put(id, effect);
        if (soundTime(effect) == 0) playSound(client, effect);
        return true;
    }

    private static double soundTime(KillEffectInstance effect) {
        return switch (effect) {
            case LightningEffect lightning -> LightningEffect.IMPACT;
            case VortexEffect vortex -> VortexEffect.COLLAPSE;
            default -> 0;
        };
    }

    private static void playSound(MinecraftClient client, KillEffectInstance effect) {
        var settings = ModuleManager.KILL_EFFECT;
        float volume = settings.soundVolume.get();
        if (!settings.sound.get() || volume <= 0) return;
        var sound = switch (effect) {
            case LightningEffect lightning -> SoundEvents.ENTITY_LIGHTNING_BOLT_THUNDER;
            case FrostEffect frost -> SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME;
            case SoulEffect soul -> SoundEvents.PARTICLE_SOUL_ESCAPE.value();
            case VortexEffect vortex -> SoundEvents.ENTITY_GENERIC_EXPLODE.value();
            default -> SoundEvents.BLOCK_GLASS_BREAK;
        };
        float pitch = switch (effect) {
            case LightningEffect lightning -> 1.12f;
            case FrostEffect frost -> .78f;
            case SoulEffect soul -> .92f;
            case VortexEffect vortex -> .76f;
            default -> 1.18f;
        };
        var pos = effect.player.position;
        client.getSoundManager().play(new PositionedSoundInstance(sound, SoundCategory.PLAYERS,
                volume, pitch, Random.create(effect.seed), pos.x, pos.y, pos.z));
    }

    public static boolean hides(int id) {
        return world != null && world == MinecraftClient.getInstance().world && ModuleManager.KILL_EFFECT.isEnabled()
                && ModuleManager.KILL_EFFECT.hideDeathModel.get() && ACTIVE.containsKey(id);
    }
}
