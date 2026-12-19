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
    @Inject(method = "drawButton", at = @At("HEAD"), cancellable = true)
    private void somevisuals$style(DrawContext ctx, CallbackInfo ci) {
        if (!MenuBackdrop.applies(MinecraftClient.getInstance().currentScreen)) return;
        var button = (PressableWidget) (Object) this;
        boolean selected = button.active && button.isSelected();
        Render2D.gradientV(ctx, button.getX(), button.getY(), button.getWidth(), button.getHeight(), 5,
                selected ? 0xF1324860 : 0xE7192635, selected ? 0xF1203042 : 0xF0101926);
        Render2D.outline(ctx, button.getX(), button.getY(), button.getWidth(), button.getHeight(), 5, 0.7f,
                selected ? 0xFF9DB9DA : 0x5588B1CA);
        ci.cancel();
    }
}
