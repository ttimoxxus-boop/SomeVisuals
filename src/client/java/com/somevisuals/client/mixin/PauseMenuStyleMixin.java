package com.somevisuals.client.mixin;

import com.somevisuals.client.gui.menu.MenuBackdrop;
import com.somevisuals.client.hud.HudDraw;
import com.somevisuals.client.render.font.Fonts;
import com.somevisuals.client.utility.StreamerPrivacy;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.GameMenuScreen;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameMenuScreen.class)
abstract class PauseMenuStyleMixin extends Screen {
    protected PauseMenuStyleMixin(Text title) { super(title); }

    @Inject(method = "init()V", at = @At("RETURN"))
    private void somevisuals$layout(CallbackInfo ci) {
        if (!MenuBackdrop.pause(this)) return;
        for (var child : children()) if (child instanceof net.minecraft.client.gui.widget.TextWidget text && text.getMessage().equals(getTitle())) text.visible = false;
        var buttons = children().stream().filter(ButtonWidget.class::isInstance).map(ButtonWidget.class::cast).toList();
        int step = somevisuals$step(), top = somevisuals$top(), x = MenuBackdrop.gutter(width);
        int w = Math.min(width - x - 8, 270);
        // Keep the original buttons and listeners, including disconnect and custom options.
        for (int i = 0; i < buttons.size(); i++) {
            var button = buttons.get(i);
            button.setX(x);
            button.setY(top + i * step);
            button.setWidth(w);
            button.setHeight(step);
        }
    }

    @Inject(method = "renderBackground", at = @At("HEAD"), cancellable = true)
    private void somevisuals$scene(DrawContext ctx, int mx, int my, float delta, CallbackInfo ci) {
        if (!MenuBackdrop.pause(this)) return;
        MenuBackdrop.drawWorld(ctx);
        int x = MenuBackdrop.gutter(width), top = somevisuals$top();
        String context = client.isInSingleplayer() ? Text.translatable("menu.singleplayer").getString()
                : Text.translatable("menu.multiplayer").getString();
        Fonts.REGULAR.drawCentered(ctx, context.toUpperCase(java.util.Locale.ROOT), x, top - 13, 6, 0xFFB8B8B8);
        String user = StreamerPrivacy.name(client.getSession().getUsername());
        Fonts.REGULAR.drawCentered(ctx, user, width - x - 18 - Fonts.REGULAR.width(user, 8), 16, 8, -1);
        if (client.player != null) HudDraw.head(ctx, client.player, width - x - 13, 9, 13);
        Fonts.REGULAR.drawCentered(ctx, "SOME VISUALS  /  1.21.11", x, height - 11, 5.5f, 0xFFAAAAAA);
        ci.cancel();
    }

    @org.spongepowered.asm.mixin.Unique private int somevisuals$step() { return Math.clamp(height / 16, 10, 25); }
    @org.spongepowered.asm.mixin.Unique private int somevisuals$top() {
        long count = children().stream().filter(ButtonWidget.class::isInstance).count();
        return Math.max(22, Math.min(Math.round(height * .27f), height - (int) count * somevisuals$step() - 22));
    }
}
