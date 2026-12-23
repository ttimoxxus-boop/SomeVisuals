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
    @Inject(method = "drawSelectionHighlight", at = @At("HEAD"), cancellable = true)
    private void somevisuals$selection(DrawContext ctx, @org.spongepowered.asm.mixin.injection.Coerce Object row, int color, CallbackInfo ci) {
        if (!MenuBackdrop.applies(MinecraftClient.getInstance().currentScreen)) return;
        var list = (EntryListWidget<?>) (Object) this;
        int index = list.children().indexOf(row);
        if (index < 0) return;
        int top = list.getRowTop(index), height = list.getRowBottom(index) - top;
        int x = list.getRowLeft();
        Render2D.gradientH(ctx, x, top, list.getRowWidth(), height, 5, 0xA72B2B2B, 0x40171717);
        float y = top + height * .23f, h = height * .54f;
        Render2D.shadow(ctx, x + 2, y, 1, h, .5f, 4, 0xA0FFFFFF);
        Render2D.rect(ctx, x + 2, y, 1, h, .5f, 0xFFF4F4F4);
        ci.cancel();
    }
    @Inject(method = "drawMenuListBackground", at = @At("HEAD"), cancellable = true)
    private void somevisuals$list(DrawContext ctx, CallbackInfo ci) {
        if (!MenuBackdrop.applies(MinecraftClient.getInstance().currentScreen)) return;
        var list = (EntryListWidget<?>) (Object) this;
        float width = Math.min(list.getWidth() - 12, list.getRowWidth() + 36);
        Render2D.rect(ctx, list.getX() + (list.getWidth() - width) / 2, list.getY() + 2,
                 width, list.getHeight() - 4, 5, 0x32101010);
        ci.cancel();
    }

    @Inject(method = "drawHeaderAndFooterSeparators", at = @At("HEAD"), cancellable = true)
    private void somevisuals$separators(DrawContext ctx, CallbackInfo ci) {
        if (MenuBackdrop.applies(MinecraftClient.getInstance().currentScreen)) ci.cancel();
    }
}
