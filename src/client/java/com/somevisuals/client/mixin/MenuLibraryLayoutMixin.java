package com.somevisuals.client.mixin;

import com.somevisuals.client.gui.menu.MenuBackdrop;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.multiplayer.MultiplayerScreen;
import net.minecraft.client.gui.screen.world.SelectWorldScreen;
import net.minecraft.client.gui.widget.ButtonWidget;
import net.minecraft.client.gui.widget.EntryListWidget;
import net.minecraft.client.gui.widget.TextFieldWidget;
import net.minecraft.client.gui.widget.TextWidget;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({SelectWorldScreen.class, MultiplayerScreen.class})
abstract class MenuLibraryLayoutMixin extends Screen {
    protected MenuLibraryLayoutMixin(Text title) { super(title); }

    @Inject(method = "refreshWidgetPositions", at = @At("RETURN"))
    private void somevisuals$layout(CallbackInfo ci) {
        int left = MenuBackdrop.gutter(width), top = 53;
        boolean worlds = (Object) this instanceof SelectWorldScreen;
        for (var child : children()) {
            if (child instanceof TextWidget title && title.getMessage().equals(getTitle())) title.visible = false;
            if (child instanceof TextFieldWidget search) {
                search.setX(left + 6);
                search.setY(53);
                search.setWidth(Math.min(162, Math.max(12, width - left * 2 - 12)));
                search.setDrawsBackground(false);
                search.setTextShadow(false);
            }
            if (child instanceof EntryListWidget<?> list) {
                int listTop = top + (worlds ? 25 : 0);
                int area = worlds && width >= 740 ? Math.max(278, Math.round(width * .36f)) : width - left * 2;
                list.setDimensionsAndPosition(area, Math.max(20, height - listTop - 63), left, listTop);
            }
        }
        var actions = children().stream().filter(ButtonWidget.class::isInstance).map(ButtonWidget.class::cast).toList();
        if (width < 460 || actions.isEmpty()) return;
        int actionW = Math.min(87, (width - 2 * left - 12) / actions.size());
        int next = width - left - actionW;
        for (var action : actions) {
            boolean back = action.getMessage().equals(Text.translatable("gui.back")) || action.getMessage().equals(Text.translatable("gui.cancel"));
            action.setWidth(actionW - 3);
            action.setX(back ? left : next);
            action.setY(height - 35);
            if (!back) next -= actionW;
        }
    }
}
