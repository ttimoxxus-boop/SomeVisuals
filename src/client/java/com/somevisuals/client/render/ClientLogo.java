package com.somevisuals.client.render;

import com.somevisuals.client.SomeVisualsClient;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.texture.AbstractTexture;
import net.minecraft.client.texture.TextureSetup;
import net.minecraft.util.Identifier;

public final class ClientLogo {

    private static final Identifier TEXTURE = Identifier.of(SomeVisualsClient.MOD_ID, "textures/logo.png");
    private static GpuImage recolored;
    private static int previousDark, previousLight;
    private static boolean failed;

    private ClientLogo() {
    }

    public static void draw(DrawContext ctx, float x, float y, float size) {
        AbstractTexture texture = MinecraftClient.getInstance().getTextureManager().getTexture(TEXTURE);
        var theme = com.somevisuals.client.module.ModuleManager.COLORS;
        if (!theme.logoStyle.is("Оригинал") && !failed) {
            int dark = 0xFF000000, light = 0xFFFFFFFF;
            if (theme.logoStyle.is("Цвета темы")) {
                dark = com.somevisuals.client.util.Colors.lerp(theme.primary.get() | 0xFF000000, 0xFF080A10, .72f);
                light = theme.secondary.get();
            } else if (theme.logoStyle.is("Свои цвета")) {
                dark = theme.logoDark.get();
                light = theme.logoLight.get();
            }
            if (recolored == null || dark != previousDark || light != previousLight) recolor(dark, light);
            if (recolored != null) texture = recolored;
        }
        TextureSetup setup = TextureSetup.of(texture.getGlTextureView(), RenderSystem.getSamplerCache().get(FilterMode.LINEAR));
        Render2D.texture(ctx, setup, Render2D.snap(x), Render2D.snap(y), size, size, 0f, 0f, 1f, 1f, 0xFFFFFFFF);
    }

    private static void recolor(int dark, int light) {
        try (var source = ClientLogo.class.getResourceAsStream("/assets/somevisuals/textures/logo.png")) {
            if (source == null) { failed = true; return; }
            var image = net.minecraft.client.texture.NativeImage.read(source);
            for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) {
                int pixel = image.getColorArgb(x, y);
                float luma = ((pixel >> 16 & 255) * .2126f + (pixel >> 8 & 255) * .7152f + (pixel & 255) * .0722f) / 255f;
                int rgb = com.somevisuals.client.util.Colors.lerp(dark, light, luma);
                image.setColorArgb(x, y, (pixel & 0xFF000000) | (rgb & 0xFFFFFF));
            }
            if (recolored != null) recolored.close();
            recolored = new GpuImage("Some Visuals logo", image);
            previousDark = dark;
            previousLight = light;
        } catch (java.io.IOException ignored) { failed = true; }
    }

    public static void close() {
        if (recolored != null) recolored.close();
        recolored = null;
    }
}
