package com.somevisuals.client.gui.menu;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.FilterMode;
import com.somevisuals.client.SomeVisualsClient;
import net.minecraft.client.texture.TextureSetup;
import net.minecraft.util.Identifier;
import com.somevisuals.client.render.Render2D;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.world.CreateWorldScreen;
import net.minecraft.client.gui.screen.world.SelectWorldScreen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen;

public final class MenuBackdrop {
    private static final Identifier BACKDROP = Identifier.of(SomeVisualsClient.MOD_ID, "textures/menu/rainy-city.png");
    private static final int FRAME_COLOR = 0xFF080D14;
    static final int MARGIN = 6;

    private MenuBackdrop() {}

    public static boolean applies(Screen screen) {
        return screen instanceof SelectWorldScreen || screen instanceof CreateWorldScreen || screen instanceof MultiplayerScreen;
    }

    public static void draw(DrawContext ctx, MinecraftClient client, int width, int height, long openedAt) {
        ctx.fill(0, 0, width, height, FRAME_COLOR);
        if (width <= 0 || height <= 0) return;
        var texture = client.getTextureManager().getTexture(BACKDROP);
        var view = texture.getGlTextureView();
        float imageAspect = (float) view.getWidth(0) / view.getHeight(0);
        float aspect = (float) width / height;
        float u = Math.min(1, aspect / imageAspect), v = Math.min(1, imageAspect / aspect);
        var setup = TextureSetup.of(view, RenderSystem.getSamplerCache().get(FilterMode.LINEAR));
        Render2D.texture(ctx, setup, 0, 0, width, height,
                (1 - u) / 2, (1 - v) / 2, (1 + u) / 2, (1 + v) / 2, 0xFFFFFFFF);
        var tint = com.somevisuals.client.gui.Theme.interfaceTint();
        Render2D.gradientV(ctx, 0, 0, width, height, 0, 0x30101B2C, 0x88101928);
        if ((tint >>> 24) != 0) ctx.fill(0, 0, width, height, com.somevisuals.client.util.Colors.fade(tint, .36f));
        if (openedAt != 0) drawRain(ctx, client, width, height, openedAt);
    }

    private static void drawRain(DrawContext ctx, MinecraftClient client, int width, int height, long openedAt) {
        float intensity = client.options.getDistortionEffectScale().getValue().floatValue();
        if (intensity <= 0) return;
        ctx.enableScissor(0, 0, width, height);
        var matrices = ctx.getMatrices();
        matrices.pushMatrix();
        try {
            matrices.translate(width / 2f, height / 2f);
            matrices.rotate(0.26f);
            double elapsed = (System.nanoTime() - openedAt) / 1e9;
            for (int i = 0; i < 38; i++) {
                float x = ((i * 197 % 389) / 389f - 0.5f) * (width + height * 0.3f);
                float travel = height + width * 0.28f + 32;
                float y = (float) (((i * 71.0 + elapsed * (92 + i % 7 * 12)) % travel) - travel / 2);
                Render2D.gradientV(ctx, x, y, 0.65f, 7 + i % 9, 0, 0x009AC2DB,
                        com.somevisuals.client.util.Colors.fade(0x399AC2DB, intensity));
            }
        } finally {
            matrices.popMatrix();
            ctx.disableScissor();
        }
    }

}
