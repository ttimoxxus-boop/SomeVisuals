package com.somevisuals.client.mixin;

import com.somevisuals.client.module.ModuleManager;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.util.DefaultSkinHelper;
import net.minecraft.entity.player.SkinTextures;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(AbstractClientPlayerEntity.class)
abstract class PlayerSkinMixin {
    @Inject(method = "getSkin", at = @At("HEAD"), cancellable = true)
    private void somevisuals$defaultSkin(CallbackInfoReturnable<SkinTextures> ci) {
        if (ModuleManager.STREAMER.isEnabled()) ci.setReturnValue(DefaultSkinHelper.getSteve());
    }
}
