package com.somevisuals.client.mixin;

import com.somevisuals.client.module.ModuleManager;
import com.somevisuals.client.render.Render2D;
import com.somevisuals.client.util.Colors;
import net.minecraft.util.Identifier;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.render.RenderTickCounter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(InGameHud.class)
abstract class CrosshairMixin {
    @org.spongepowered.asm.mixin.Unique
    private final com.somevisuals.client.util.Anim somevisuals$lowHealth = new com.somevisuals.client.util.Anim(9f);

    @Inject(method = "render", at = @At("HEAD"))
    private void somevisuals$healthVignette(DrawContext ctx, RenderTickCounter ticks, CallbackInfo ci) {
        var settings = ModuleManager.LOW_HEALTH;
        var client = MinecraftClient.getInstance();
        if (!settings.active() || client.player == null || client.player.isSpectator() || client.options.hudHidden) {
            somevisuals$lowHealth.snap(0);
            return;
        }
        float health = client.player.getHealth() / Math.max(1, client.player.getMaxHealth());
        float limit = settings.threshold.get() / 100f;
        float intensity = somevisuals$lowHealth.to(Math.clamp((limit - health) / limit, 0, 1)).get();
        if (intensity < .002f) return;
        float pulse = settings.pulse.get() ? (float) (.85 + .15 * Math.sin(System.nanoTime() / 190_000_000.0)) : 1;
        int tint = Colors.withAlpha(0xFFBE0B23, intensity * pulse * settings.strength.get() / 100f);
        float w = ctx.getScaledWindowWidth(), h = ctx.getScaledWindowHeight();
        float dx = w * .16f, dy = h * .23f;
        int clear = tint & 0xFFFFFF;
        Render2D.gradientH(ctx, 0, 0, dx, h, 0, tint, clear);
        Render2D.gradientH(ctx, w - dx, 0, dx, h, 0, clear, tint);
        Render2D.gradientV(ctx, 0, 0, w, dy, 0, tint, clear);
        Render2D.gradientV(ctx, 0, h - dy, w, dy, 0, clear, tint);
        ctx.createNewRootLayer();
    }
    @Inject(method = "renderOverlay", at = @At("HEAD"), cancellable = true)
    private void somevisuals$pumpkin(DrawContext ctx, Identifier texture, float opacity, CallbackInfo ci) {
        if (ModuleManager.TWEAKS.active() && ModuleManager.TWEAKS.pumpkin.get()
                && (texture.getPath().endsWith("pumpkinblur.png") || texture.getPath().equals("misc/pumpkinblur"))) ci.cancel();
    }

    @Inject(method = "renderSpyglassOverlay", at = @At("TAIL"))
    private void somevisuals$scope(DrawContext ctx, float scale, CallbackInfo ci) {
        var scope = ModuleManager.SCOPE;
        if (!scope.active()) return;
        float w = ctx.getScaledWindowWidth(), h = ctx.getScaledWindowHeight();
        float x = w / 2, y = h / 2, radius = Math.min(w, h) * Math.min(scale, 1f) * 0.32f;
        int tint = scope.tint.get();
        ctx.createNewRootLayer();
        // Keep vanilla's aperture; shade the rim inside it without washing out its center.
        for (int i = 0; i < 10; i++) {
            float band = radius * (.025f * i + .77f);
            int shade = Colors.withAlpha(0xFF000000, scope.shade.get() * i / 12f);
            Render2D.circleOutline(ctx, x, y, band, radius * .029f, shade);
        }
        Render2D.circleOutline(ctx, x, y, radius, 1, tint);
        if (scope.style.is("Кольцо")) return;
        float gap = Math.min(4, radius * .1f);
        for (int side : new int[]{-1, 1}) {
            float start = side < 0 ? -radius : gap;
            Render2D.rect(ctx, x + start, y - .4f, radius - gap, .8f, 0, tint);
            Render2D.rect(ctx, x - .4f, y + start, .8f, radius - gap, 0, tint);
            if (scope.style.is("Деления")) for (int i = 2; i < 8; i++) {
                float d = side * i * radius / 8;
                float tick = i % 2 == 0 ? 2 : 1;
                Render2D.rect(ctx, x + d - .35f, y - tick, .7f, 2 * tick, 0, tint);
                Render2D.rect(ctx, x - tick, y + d - .35f, 2 * tick, .7f, 0, tint);
            }
        }
        Render2D.circle(ctx, x, y, .75f, tint);
    }

    @WrapOperation(method = "renderCrosshair", at = @At(value = "INVOKE", ordinal = 0, target =
            "Lnet/minecraft/client/gui/DrawContext;drawGuiTexture(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lnet/minecraft/util/Identifier;IIII)V"))
    private void somevisuals$crosshair(DrawContext ctx, RenderPipeline pipeline, Identifier texture,
            int x, int y, int width, int height, Operation<Void> original, DrawContext context, RenderTickCounter ticks) {
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.player != null && client.player.isUsingSpyglass() && ModuleManager.SCOPE.active()) return;
        if (ModuleManager.CROSSHAIR.isEnabled() && client.player != null && !client.player.isSpectator()) {
            ModuleManager.CROSSHAIR.draw(ctx, client, ticks.getTickProgress(false));
        } else {
            original.call(ctx, pipeline, texture, x, y, width, height);
        }
    }
}
