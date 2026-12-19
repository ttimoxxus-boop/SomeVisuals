package com.somevisuals.client.mixin;

import com.somevisuals.client.module.ModuleManager;
import net.minecraft.client.world.ClientWorld;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientWorld.class)
abstract class BlockDustMixin {
    @Inject(method = {"spawnBlockBreakingParticle", "addBlockBreakParticles"}, at = @At("HEAD"), cancellable = true)
    private void somevisuals$dust(CallbackInfo ci) {
        if (ModuleManager.TWEAKS.active() && ModuleManager.TWEAKS.blocks.get()) ci.cancel();
    }
}
