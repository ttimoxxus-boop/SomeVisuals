package com.somevisuals.client.mixin;

import com.somevisuals.client.gui.menu.SomeVisualsMenu;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MinecraftClient.class)
abstract class MainMenuMixin {
    @Inject(method = "doAttack", at = @At("HEAD"), cancellable = true)
    private void somevisuals$hitDummy(CallbackInfoReturnable<Boolean> ci) {
        if (com.somevisuals.client.render.FakePlayer.hit((MinecraftClient) (Object) this)) ci.setReturnValue(true);
    }

    @ModifyVariable(method = "setScreen", at = @At("HEAD"), argsOnly = true)
    private Screen somevisuals$mainMenu(Screen screen) {
        return screen != null && screen.getClass() == TitleScreen.class ? new SomeVisualsMenu() : screen;
    }
}
