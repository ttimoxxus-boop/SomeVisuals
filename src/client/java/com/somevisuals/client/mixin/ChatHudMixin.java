package com.somevisuals.client.mixin;

import com.somevisuals.client.module.ModuleManager;
import com.somevisuals.client.utility.StreamerPrivacy;
import com.somevisuals.client.utility.ChatLineCopy;
import net.minecraft.client.gui.hud.ChatHud;
import net.minecraft.client.gui.hud.ChatHudLine;
import net.minecraft.client.MinecraftClient;
import net.minecraft.text.Text;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import java.util.List;

@Mixin(ChatHud.class)
abstract class ChatHudMixin implements ChatLineCopy {
    @Shadow @Final private List<ChatHudLine> messages;
    @Shadow @Final private List<ChatHudLine.Visible> visibleMessages;
    @Shadow private int scrolledLines;
    @Shadow public abstract int getVisibleLineCount();
    @Shadow protected abstract int getLineHeight();
    @Shadow protected abstract int getWidth();
    @Shadow protected abstract double getChatScale();
    @Shadow protected abstract void refresh();
    @Unique private ChatHudLine somevisuals$merged;
    @Unique private Text somevisuals$base;
    @Unique private int somevisuals$copies;

    @ModifyConstant(method = {"addMessage(Lnet/minecraft/client/gui/hud/ChatHudLine;)V", "addVisibleMessage", "addToMessageHistory"},
            constant = @Constant(intValue = 100))
    private int somevisuals$history(int limit) {
        return ModuleManager.CHAT_TWEAKS.isEnabled() && ModuleManager.CHAT_TWEAKS.history.get() ? 1000 : limit;
    }

    @com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(
            method = "addMessage(Lnet/minecraft/text/Text;Lnet/minecraft/network/message/MessageSignatureData;Lnet/minecraft/client/gui/hud/MessageIndicator;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/hud/ChatHud;addMessage(Lnet/minecraft/client/gui/hud/ChatHudLine;)V"))
    private void somevisuals$merge(ChatHud hud, ChatHudLine incoming,
            com.llamalad7.mixinextras.injector.wrapoperation.Operation<Void> original) {
        var settings = ModuleManager.CHAT_TWEAKS;
        var previous = messages.isEmpty() ? null : messages.getFirst();
        if (settings.isEnabled() && settings.merge.get() && previous != null
                && incoming.signature() == null && previous.signature() == null
                && java.util.Objects.equals(previous.indicator(), incoming.indicator())) {
            Text base = previous == somevisuals$merged ? somevisuals$base : previous.content();
            if (base.equals(incoming.content())) {
                somevisuals$copies = previous == somevisuals$merged ? somevisuals$copies + 1 : 2;
                somevisuals$base = base;
                somevisuals$merged = new ChatHudLine(incoming.creationTick(), base.copy().append(" [x" + somevisuals$copies + "]"), null, incoming.indicator());
                messages.set(0, somevisuals$merged);
                refresh();
                return;
            }
        }
        somevisuals$merged = null;
        somevisuals$base = null;
        original.call(hud, incoming);
    }

    @Override public String somevisuals$lineAt(double x, double y) {
        double scale = getChatScale();
        int bottom = (int) Math.floor((MinecraftClient.getInstance().getWindow().getScaledHeight() - 40) / scale);
        int row = (int) Math.floor((bottom - y / scale) / getLineHeight());
        if (x < 4 * scale || x > 4 * scale + getWidth() || row < 0 || row >= getVisibleLineCount()) return null;
        int index = row + scrolledLines;
        if (index < 0 || index >= visibleMessages.size()) return null;
        int message = -1;
        for (int i = 0; i <= index; i++) {
            if (visibleMessages.get(i).endOfEntry()) message++;
        }
        if (message < 0 || message >= messages.size()) return null;
        ChatHudLine line = messages.get(message);
        Text content = line == somevisuals$merged ? somevisuals$base : line.content();
        return net.minecraft.util.Formatting.strip(content.getString());
    }
    @ModifyVariable(method = "addMessage(Lnet/minecraft/text/Text;Lnet/minecraft/network/message/MessageSignatureData;Lnet/minecraft/client/gui/hud/MessageIndicator;)V",
            at = @At("HEAD"), argsOnly = true)
    private Text somevisuals$redact(Text message) {
        if (!ModuleManager.STREAMER.isEnabled()) return message;
        String original = message.getString();
        String filtered = StreamerPrivacy.chat(original);
        return original.equals(filtered) ? message : Text.literal(filtered);
    }
}
