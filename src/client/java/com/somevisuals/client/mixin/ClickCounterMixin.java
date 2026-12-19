package com.somevisuals.client.mixin;

import com.somevisuals.client.hud.HudManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.Mouse;
import net.minecraft.client.input.MouseInput;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Mouse.class)
abstract class ClickCounterMixin {
    @Inject(method = "onMouseButton", at = @At("HEAD"))
    private void somevisuals$click(long window, MouseInput input, int action, CallbackInfo ci) {
        var client = MinecraftClient.getInstance();
        if (client.player != null && client.currentScreen == null && action == GLFW.GLFW_PRESS) {
            HudManager.KEYS.click(input.button());
            if (input.button() == GLFW.GLFW_MOUSE_BUTTON_LEFT
                    && !(client.crosshairTarget instanceof net.minecraft.util.hit.EntityHitResult)
                    && !com.somevisuals.client.render.FakePlayer.isAimedAt(client)) HudManager.HIT_COUNTER.reset();
        }
    }
}
