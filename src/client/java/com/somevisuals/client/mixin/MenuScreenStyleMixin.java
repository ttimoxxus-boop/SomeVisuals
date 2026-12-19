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
        MenuBackdrop.draw(ctx, MinecraftClient.getInstance(), ctx.getScaledWindowWidth(), ctx.getScaledWindowHeight(), 0);
        ci.cancel();
    }
}
