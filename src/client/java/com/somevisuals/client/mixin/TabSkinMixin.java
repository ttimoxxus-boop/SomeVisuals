package com.somevisuals.client.mixin;

import com.somevisuals.client.module.ModuleManager;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.util.DefaultSkinHelper;
import net.minecraft.entity.player.SkinTextures;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(PlayerListEntry.class)
abstract class TabSkinMixin {
    @Inject(method = "getSkinTextures", at = @At("HEAD"), cancellable = true)
    private void somevisuals$defaultSkin(CallbackInfoReturnable<SkinTextures> ci) {
        if (ModuleManager.STREAMER.isEnabled()) ci.setReturnValue(DefaultSkinHelper.getSteve());
    }
}
