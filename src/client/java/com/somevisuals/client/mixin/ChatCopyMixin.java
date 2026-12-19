package com.somevisuals.client.mixin;

import com.somevisuals.client.hud.Notifications;
import com.somevisuals.client.module.ModuleManager;
import com.somevisuals.client.utility.ChatLineCopy;
import com.somevisuals.client.utility.ChatTools;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Click;
import net.minecraft.client.gui.screen.ChatScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChatScreen.class)
abstract class ChatCopyMixin {
    @ModifyVariable(method = "sendMessage", at = @At("HEAD"), argsOnly = true)
    private String somevisuals$correctLayout(String message) {
        return ChatTools.correctLayout(message);
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void somevisuals$copy(Click click, boolean doubled, CallbackInfoReturnable<Boolean> ci) {
        var settings = ModuleManager.CHAT_TWEAKS;
        if (!settings.isEnabled() || !settings.copy.get() || click.button() != 1) return;
        var client = MinecraftClient.getInstance();
        String text = ((ChatLineCopy) client.inGameHud.getChatHud()).somevisuals$lineAt(click.x(), click.y());
        if (text == null) return;
        client.keyboard.setClipboard(text);
        if (ModuleManager.NOTIFICATIONS.isEnabled()) Notifications.push("Скопировано в буфер", true);
        else if (client.player != null) client.player.sendMessage(net.minecraft.text.Text.literal("Скопировано в буфер"), true);
        ci.setReturnValue(true);
    }
}
