package com.somevisuals.client.hud;

import com.somevisuals.client.gui.Theme;

import com.somevisuals.client.module.ModuleManager;
import com.somevisuals.client.render.Render2D;
import com.somevisuals.client.util.Colors;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.InventoryScreen;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.texture.AbstractTexture;
import net.minecraft.client.texture.TextureSetup;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.util.Identifier;
import org.joml.Vector2f;

public final class HudDraw {
    public static final float PAD_X = 8, PAD_Y = 5, RADIUS = 6;
    public static final int TEXT = 0xFFFFFFFF, LABEL = 0xFF8E929B, TRACK = 0x20FFFFFF;

    private HudDraw() {
    }

    public static void glass(DrawContext ctx, float x, float y, float w, float h, float r) {
        card(ctx, x, y, w, h, r);
    }

    public static void item(DrawContext ctx, ItemStack stack, float x, float y, float size) {
        if (stack.isEmpty()) return;
        ctx.getMatrices().pushMatrix();
        ctx.getMatrices().translate(x, y);
        ctx.getMatrices().scale(size / 16f, size / 16f);
        ctx.drawItem(stack, 0, 0);
        ctx.getMatrices().popMatrix();
    }

    public static void card(DrawContext ctx, float x, float y, float w, float h, float radius) {
        int tint = Theme.interfaceSurface(0xFF111318);
        Render2D.shadow(ctx, x, y + 1, w, h, radius, 7, 0x39000000);
        boolean blurred = ModuleManager.HUD.blur.get() && Render2D.blur(ctx, x, y, w, h, radius,
                Colors.withAlpha(tint, ModuleManager.HUD.glass.get()));
        Render2D.gradientV(ctx, x, y, w, h, radius,
                Colors.withAlpha(Colors.lerp(tint, TEXT, .04f), blurred ? .78f : .94f),
                Colors.withAlpha(tint, blurred ? .82f : .97f));
        Render2D.panelBorder(ctx, x, y, w, h, radius);
    }

    public static void inset(DrawContext ctx, float x, float y, float w, float h, float radius) {
        Render2D.rect(ctx, x, y, w, h, radius, 0x5007080C);
    }

    public static void dial(DrawContext ctx, float x, float y, float radius, float fraction, int color) {
        Render2D.circleOutline(ctx, x, y, radius, 1, 0x27FFFFFF);
        Render2D.circle(ctx, x, y, radius - 1.5f, 0x21070D15);
        Render2D.arc(ctx, x, y, radius, 1, fraction, color);
    }

    public static void durability(DrawContext ctx, ItemStack stack, float x, float y, float w) {
        if (ModuleManager.ARMOR_COLOR.isEnabled() && ModuleManager.ARMOR_DURABILITY.get() && stack.isDamageable()) {
            float fraction = durabilityPercent(stack) / 100f;
            Render2D.rect(ctx, x, y, w, 1.6f, .8f, 0x80000000);
            if (fraction > 0) Render2D.gradientH(ctx, x, y, w * fraction, 1.6f, .8f,
                    ModuleManager.ARMOR_START.get(), ModuleManager.ARMOR_END.get());
            return;
        }
        if (stack.isEmpty() || !stack.isItemBarVisible()) return;
        float t = stack.getItemBarStep() / 13f;
        int color = 0xFF000000 | stack.getItemBarColor();
        Render2D.rect(ctx, x, y, w, 1.6f, 0.8f, 0x50000000);
        Render2D.rect(ctx, x, y, Math.max(1.6f, w * t), 1.6f, 0.8f, color);
    }

    public static int durabilityPercent(ItemStack stack) {
        if (stack.isEmpty() || !stack.isDamageable() || stack.getMaxDamage() <= 0) return -1;
        int remaining = Math.clamp(stack.getMaxDamage() - stack.getDamage(), 0, stack.getMaxDamage());
        return (int) Math.ceil(100.0 * remaining / stack.getMaxDamage());
    }

    public static void head(DrawContext ctx, LivingEntity entity, float x, float y, float size) {
        if (entity instanceof AbstractClientPlayerEntity player) {
            Identifier skin = player.getSkin().body().texturePath();
            AbstractTexture texture = MinecraftClient.getInstance().getTextureManager().getTexture(skin);
            TextureSetup setup = TextureSetup.of(texture.getGlTextureView(), RenderSystem.getSamplerCache().get(FilterMode.NEAREST));
            Render2D.portrait(ctx, setup, x, y, size, 5);
            return;
        }
        Vector2f p = ctx.getMatrices().transformPosition(x, y, new Vector2f());
        float k = ctx.getMatrices().m00();
        int x1 = Math.round(p.x), y1 = Math.round(p.y), s = Math.round(size * k);
        ctx.getMatrices().pushMatrix();
        ctx.getMatrices().identity();
        float extent = Math.max(entity.getHeight(), entity.getWidth());
        int scale = Math.max(4, Math.round(s * 0.9f / Math.max(0.6f, extent)));
        InventoryScreen.drawEntity(ctx, x1, y1, x1 + s, y1 + s, scale, 0.0625f, x1 + s / 2f + 6f, y1 + s * 0.35f, entity);
        ctx.getMatrices().popMatrix();
    }
}
