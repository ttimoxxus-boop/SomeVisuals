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
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.gui.screen.world.CreateWorldScreen;
import net.minecraft.client.gui.screen.world.SelectWorldScreen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen;
import com.somevisuals.client.render.font.Fonts;
import com.somevisuals.client.util.Colors;

public final class MenuBackdrop {
    private static final Identifier BACKDROP = Identifier.of(SomeVisualsClient.MOD_ID, "textures/menu/rainy-city.png");

    private MenuBackdrop() {}

    public static boolean applies(Screen screen) {
        return screen instanceof SelectWorldScreen || screen instanceof CreateWorldScreen || screen instanceof MultiplayerScreen;
    }

    public static boolean pause(Screen screen) {
        return screen instanceof GameMenuScreen menu && menu.shouldShowMenu();
    }

    public static int gutter(int width) { return Math.max(12, Math.round(width * .062f)); }

    public static void action(DrawContext ctx, String label, float x, float y, float w, float h,
                              float size, boolean primary, boolean active, float hover) {
        var matrices = ctx.getMatrices();
        float shift = 3 * hover;
        String text = label.toUpperCase(java.util.Locale.ROOT);
        float typeWidth = .73f;
        text = Fonts.REGULAR.trim(text, size, Math.max(1, (w - shift - 3) / typeWidth));
        float line = Math.min(42, Fonts.REGULAR.width(text, size) * typeWidth);
        if (hover > .01f) Render2D.gradientH(ctx, x + shift, y + h - 1, line, .55f, .27f,
                Colors.fade(0xFFFFFFFF, hover * .75f), 0x00FFFFFF);
        matrices.pushMatrix();
        try {
            matrices.translate(x + shift, y + h * .5f);
            matrices.scale(typeWidth, 1);
            Fonts.REGULAR.drawCentered(ctx, text, 0, 0, size,
                    active ? Colors.lerp(primary ? 0xFFF2F2F2 : 0xFFACACAC, -1, hover) : 0xFF686868);
        } finally { matrices.popMatrix(); }
    }

    public static void draw(DrawContext ctx, MinecraftClient client, int width, int height) {
        if (width <= 0 || height <= 0) return;
        var view = client.getTextureManager().getTexture(BACKDROP).getGlTextureView();
        Render2D.monochromeScene(ctx, TextureSetup.of(view, RenderSystem.getSamplerCache().get(FilterMode.LINEAR)), width, height, false);
    }

    public static void drawWorld(DrawContext ctx) {
        com.somevisuals.client.render.BlurEffect.capture(ctx);
        var setup = com.somevisuals.client.render.BlurEffect.setup();
        int w = ctx.getScaledWindowWidth(), h = ctx.getScaledWindowHeight();
        if (setup != null) Render2D.monochromeScene(ctx, setup, w, h, true);
        else Render2D.gradientH(ctx, 0, 0, w, h, 0, 0xE0101010, 0x68101010);
    }

}
