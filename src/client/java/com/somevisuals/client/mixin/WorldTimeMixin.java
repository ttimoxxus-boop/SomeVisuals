package com.somevisuals.client.mixin;

import com.somevisuals.client.module.ModuleManager;
import net.minecraft.client.world.ClientWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ClientWorld.Properties.class)
abstract class WorldTimeMixin {
    @Inject(method = "getTimeOfDay", at = @At("HEAD"), cancellable = true)
    private void somevisuals$time(CallbackInfoReturnable<Long> ci) {
        var world = ModuleManager.CUSTOM_WORLD;
        if (!world.active()) return;
        switch (world.time.get()) {
            case "Рассвет" -> ci.setReturnValue(0L);
            case "День" -> ci.setReturnValue(6000L);
            case "Закат" -> ci.setReturnValue(12000L);
            case "Ночь" -> ci.setReturnValue(18000L);
        }
    }
}
