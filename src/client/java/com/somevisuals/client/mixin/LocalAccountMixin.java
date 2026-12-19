package com.somevisuals.client.mixin;

import com.mojang.authlib.GameProfile;
import com.somevisuals.client.utility.LocalAccounts;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.session.Session;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(MinecraftClient.class)
abstract class LocalAccountMixin {
    @Inject(method = "getSession", at = @At("HEAD"), cancellable = true)
    private void somevisuals$session(CallbackInfoReturnable<Session> ci) {
        var selected = LocalAccounts.selected();
        if (selected != null) ci.setReturnValue(selected);
    }

    @Inject(method = "getGameProfile", at = @At("HEAD"), cancellable = true)
    private void somevisuals$profile(CallbackInfoReturnable<GameProfile> ci) {
        var selected = LocalAccounts.selected();
        if (selected != null) ci.setReturnValue(LocalAccounts.profile(selected));
    }

    @Inject(method = "isRealmsEnabled", at = @At("HEAD"), cancellable = true)
    private void somevisuals$disableRealmsForLocalProfile(CallbackInfoReturnable<Boolean> ci) {
        if (LocalAccounts.selected() != null) ci.setReturnValue(false);
    }
}
