package com.somevisuals.client.mixin;

import com.somevisuals.client.module.ModuleManager;
import net.minecraft.client.sound.SoundInstance;
import net.minecraft.client.sound.SoundManager;
import net.minecraft.client.sound.SoundSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(SoundManager.class)
abstract class HitSoundMixin {
    @Inject(method = "play(Lnet/minecraft/client/sound/SoundInstance;)Lnet/minecraft/client/sound/SoundSystem$PlayResult;",
            at = @At("HEAD"), cancellable = true)
    private void somevisuals$replaceAttackSound(SoundInstance sound, CallbackInfoReturnable<SoundSystem.PlayResult> ci) {
        if (ModuleManager.HIT_SOUND.muteVanillaAttack(sound) || ModuleManager.TOTEM_SOUND.muteVanillaTotem(sound)) {
            ci.setReturnValue(SoundSystem.PlayResult.NOT_STARTED);
        }
    }
}
