package com.somevisuals.client.mixin;

import com.somevisuals.client.gui.menu.MenuBackdrop;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Screen.class)
abstract class MenuScreenStyleMixin {
    @Inject(method = "renderInGameBackground", at = @At("RETURN"))
    private void somevisuals$tintInGame(DrawContext ctx, CallbackInfo ci) {
        somevisuals$paintTint(ctx, 0, 0, ctx.getScaledWindowWidth(), ctx.getScaledWindowHeight());
    }

    @Inject(method = "renderDarkening(Lnet/minecraft/client/gui/DrawContext;IIII)V", at = @At("RETURN"))
    private void somevisuals$tintBackground(DrawContext ctx, int x, int y, int width, int height, CallbackInfo ci) {
        somevisuals$paintTint(ctx, x, y, width, height);
    }

    @org.spongepowered.asm.mixin.Unique
    private static void somevisuals$paintTint(DrawContext ctx, int x, int y, int width, int height) {
        int color = com.somevisuals.client.gui.Theme.interfaceTint();
        if ((color >>> 24) != 0) ctx.fill(x, y, x + width, y + height, com.somevisuals.client.util.Colors.fade(color, .30f));
    }
    @Inject(method = "renderBackground", at = @At("HEAD"), cancellable = true)
    private void somevisuals$background(DrawContext ctx, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        if (!MenuBackdrop.applies((Screen) (Object) this)) return;
        MenuBackdrop.draw(ctx, MinecraftClient.getInstance(), ctx.getScaledWindowWidth(), ctx.getScaledWindowHeight());
        Screen screen = (Screen) (Object) this;
        if (screen instanceof net.minecraft.client.gui.screen.world.SelectWorldScreen
                || screen instanceof net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen) {
            int w = ctx.getScaledWindowWidth(), h = ctx.getScaledWindowHeight();
            int left = MenuBackdrop.gutter(w);
            MenuBackdrop.action(ctx, screen.getTitle().getString(), left, 10, w - 2 * left, 28,
                    Math.clamp(h * .058f, 13, 30), true, true, 0);
            for (var child : screen.children()) if (child instanceof net.minecraft.client.gui.widget.TextFieldWidget search) {
                com.somevisuals.client.render.Render2D.rect(ctx, search.getX() - 6, search.getY(), search.getWidth() + 12,
                        search.getHeight(), 5, search.isFocused() ? 0xDF232323 : 0xCE171717);
                com.somevisuals.client.render.Render2D.panelBorder(ctx, search.getX() - 6, search.getY(), search.getWidth() + 12, search.getHeight(), 5);
            }
            var list = screen.children().stream().filter(net.minecraft.client.gui.widget.EntryListWidget.class::isInstance)
                    .map(el -> (net.minecraft.client.gui.widget.EntryListWidget<?>) el).findFirst().orElse(null);
            if (list != null) {
                boolean worlds = screen instanceof net.minecraft.client.gui.screen.world.SelectWorldScreen;
                var label = net.minecraft.text.Text.translatable(worlds ? "menu.somevisuals.worldCount" : "menu.somevisuals.serverCount", list.children().size());
                com.somevisuals.client.render.font.Fonts.REGULAR.drawCentered(ctx, label.getString(), left, 43, 6, 0xFFAAAAAA);
                if (worlds && w >= 740 && list.getSelectedOrNull() instanceof net.minecraft.client.gui.screen.world.WorldListWidget.WorldEntry world) {
                    float x0 = w * .44f, y0 = 53, areaW = w - left - x0, areaH = Math.max(50, h - 126);
                    com.somevisuals.client.render.Render2D.gradientV(ctx, x0, y0, areaW, areaH, 5, 0xE7242527, 0xEF101010);
                    int size = (int) Math.min(areaW * .42f, areaH * .53f);
                    var icon = ((WorldPreviewIconAccessor) (Object) world).somevisuals$icon();
                    var view = MinecraftClient.getInstance().getTextureManager().getTexture(icon.getTextureId()).getGlTextureView();
                    var setup = net.minecraft.client.texture.TextureSetup.of(view, com.mojang.blaze3d.systems.RenderSystem.getSamplerCache()
                            .get(com.mojang.blaze3d.textures.FilterMode.NEAREST));
                    com.somevisuals.client.render.Render2D.texture(ctx, setup, x0 + (areaW - size) / 2, y0 + (areaH - size) / 2,
                            size, size, 0, 0, 1, 1, -1);
                    MenuBackdrop.action(ctx, world.getLevelDisplayName(), x0 + 10, y0 + areaH - 23, areaW - 20, 20, 9, true, true, 0);
                }
            }
        }
        ci.cancel();
    }
}
