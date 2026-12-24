package com.somevisuals.client.mixin;

import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MinecraftClient.class)
abstract class WindowTitleMixin {
    @Inject(method = "getWindowTitle", at = @At("RETURN"), cancellable = true)
    private void somevisuals$brandTitle(CallbackInfoReturnable<String> ci) {
        String original = ci.getReturnValue();
        if (original == null || !original.startsWith("Minecraft")) return;
        String rest = original.substring("Minecraft".length());
        if (rest.startsWith("*")) rest = rest.substring(1);
        ci.setReturnValue("Some Visuals" + rest);
    }
}
