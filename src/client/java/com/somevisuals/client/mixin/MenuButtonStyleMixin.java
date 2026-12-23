package com.somevisuals.client.mixin;

import com.somevisuals.client.gui.menu.MenuBackdrop;
import com.somevisuals.client.render.Render2D;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.PressableWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PressableWidget.class)
abstract class MenuButtonStyleMixin {
    @org.spongepowered.asm.mixin.Unique private final com.somevisuals.client.util.Anim somevisuals$hover = new com.somevisuals.client.util.Anim(17);

    @Inject(method = "renderWidget", at = @At("HEAD"), cancellable = true)
    private void somevisuals$pauseAction(DrawContext ctx, int mx, int my, float delta, CallbackInfo ci) {
        if (!MenuBackdrop.pause(MinecraftClient.getInstance().currentScreen)) return;
        var button = (PressableWidget) (Object) this;
        if (!(button instanceof net.minecraft.client.gui.widget.ButtonWidget)) return;
        boolean primary = button.getMessage().equals(net.minecraft.text.Text.translatable("menu.returnToGame"));
        float hover = somevisuals$hover.to(button.active && (button.isHovered() || button.isFocused())).get();
        MenuBackdrop.action(ctx, button.getMessage().getString(), button.getX(), button.getY(), button.getWidth(),
                button.getHeight(), button.getHeight() * (primary ? .86f : .63f), primary, button.active, hover);
        if (button.active && button.isHovered()) ctx.setCursor(net.minecraft.client.gui.cursor.StandardCursors.POINTING_HAND);
        ci.cancel();
    }

    @Inject(method = "drawButton", at = @At("HEAD"), cancellable = true)
    private void somevisuals$style(DrawContext ctx, CallbackInfo ci) {
        if (!MenuBackdrop.applies(MinecraftClient.getInstance().currentScreen)) return;
        var button = (PressableWidget) (Object) this;
        boolean selected = button.active && button.isSelected();
        Render2D.gradientV(ctx, button.getX(), button.getY(), button.getWidth(), button.getHeight(), 5,
                selected ? 0xF1353535 : 0xD91B1B1B, selected ? 0xF1252525 : 0xD9141414);
        Render2D.outline(ctx, button.getX(), button.getY(), button.getWidth(), button.getHeight(), 5, 0.7f,
                selected ? 0x78FFFFFF : 0x16FFFFFF);
        ci.cancel();
    }
}
