package com.somevisuals.client.mixin;

import com.somevisuals.client.module.ModuleManager;
import net.minecraft.world.World;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(World.class)
abstract class WeatherMixin {
    @Inject(method = "getRainGradient", at = @At("HEAD"), cancellable = true)
    private void somevisuals$rain(float delta, CallbackInfoReturnable<Float> ci) {
        var settings = ModuleManager.CUSTOM_WORLD;
        if (!settings.active() || !((World) (Object) this).canHaveWeather()) return;
        switch (settings.weather.get()) {
            case "Ясно" -> ci.setReturnValue(0f);
            case "Дождь", "Гроза" -> ci.setReturnValue(1f);
        }
    }

    @Inject(method = "getThunderGradient", at = @At("HEAD"), cancellable = true)
    private void somevisuals$thunder(float delta, CallbackInfoReturnable<Float> ci) {
        var settings = ModuleManager.CUSTOM_WORLD;
        if (!settings.active() || !((World) (Object) this).canHaveWeather()) return;
        switch (settings.weather.get()) {
            case "Ясно", "Дождь" -> ci.setReturnValue(0f);
            case "Гроза" -> ci.setReturnValue(1f);
        }
    }
}
