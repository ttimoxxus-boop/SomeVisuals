package com.somevisuals.client.mixin;

import com.somevisuals.client.gui.menu.MenuBackdrop;
import com.somevisuals.client.render.Render2D;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.widget.EntryListWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(EntryListWidget.class)
abstract class MenuListStyleMixin {
    @Inject(method = "drawMenuListBackground", at = @At("HEAD"), cancellable = true)
    private void somevisuals$list(DrawContext ctx, CallbackInfo ci) {
        if (!MenuBackdrop.applies(MinecraftClient.getInstance().currentScreen)) return;
        var list = (EntryListWidget<?>) (Object) this;
        float width = Math.min(list.getWidth() - 12, list.getRowWidth() + 36);
        Render2D.rect(ctx, list.getX() + (list.getWidth() - width) / 2, list.getY() + 2,
                width, list.getHeight() - 4, 8, 0xBC101926);
        ci.cancel();
    }

    @Inject(method = "drawHeaderAndFooterSeparators", at = @At("HEAD"), cancellable = true)
    private void somevisuals$separators(DrawContext ctx, CallbackInfo ci) {
        if (MenuBackdrop.applies(MinecraftClient.getInstance().currentScreen)) ci.cancel();
    }
}
