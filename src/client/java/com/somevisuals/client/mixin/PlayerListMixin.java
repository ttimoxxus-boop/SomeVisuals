package com.somevisuals.client.mixin;

import com.somevisuals.client.module.ModuleManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.hud.PlayerListHud;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.network.PlayerListEntry;
import net.minecraft.client.util.InputUtil;
import net.minecraft.text.Text;
import com.somevisuals.client.utility.StreamerPrivacy;
import com.somevisuals.client.utility.FriendManager;
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Comparator;
import java.util.stream.Stream;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

@Mixin(PlayerListHud.class)
abstract class PlayerListMixin {
    @ModifyConstant(method = "render", constant = @Constant(intValue = 20))
    private int somevisuals$rows(int vanilla) {
        return ModuleManager.TAB_CUSTOMIZER.isEnabled() ? ModuleManager.TAB_ROWS.get().intValue() : vanilla;
    }

    @ModifyArg(method = "render", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/DrawContext;fill(IIIII)V", ordinal = 2), index = 4)
    private int somevisuals$rowColor(int vanilla) {
        return ModuleManager.TAB_CUSTOMIZER.isEnabled() ? ModuleManager.TAB_BACKGROUND.get() : vanilla;
    }

    @Inject(method = "renderLatencyIcon", at = @At("HEAD"), cancellable = true)
    private void somevisuals$numericPing(DrawContext ctx, int width, int x, int y, PlayerListEntry entry, CallbackInfo ci) {
        if (!ModuleManager.TAB_CUSTOMIZER.isEnabled()) return;
        var font = MinecraftClient.getInstance().textRenderer;
        int ping = entry.getLatency();
        String label = ping < 0 ? "-" : Integer.toString(ping);
        float scale = Math.min(.75f, 10f / Math.max(1, font.getWidth(label)));
        var matrices = ctx.getMatrices();
        matrices.pushMatrix();
        try {
            matrices.translate(x + width - 1, y + 1);
            matrices.scale(scale, scale);
            ctx.drawTextWithShadow(font, label, -font.getWidth(label), 0, 0xFFE9EAF1);
        } finally {
            matrices.popMatrix();
        }
        ci.cancel();
    }

    @Inject(method = "getPlayerName", at = @At("HEAD"), cancellable = true)
    private void somevisuals$redact(PlayerListEntry entry, CallbackInfoReturnable<Text> ci) {
        String name = StreamerPrivacy.name(entry.getProfile().name());
        if (ModuleManager.STREAMER.isEnabled()) ci.setReturnValue(Text.literal(name));
        else if (FriendManager.isFriend(entry.getProfile().name())) ci.setReturnValue(Text.literal("★ " + name).styled(style -> style.withColor(0xFF7CFF9B)));
    }
    @WrapOperation(method = "collectPlayerEntries", at = @At(value = "INVOKE", target = "Ljava/util/stream/Stream;limit(J)Ljava/util/stream/Stream;"))
    private Stream<PlayerListEntry> somevisuals$sort(Stream<PlayerListEntry> entries, long limit, Operation<Stream<PlayerListEntry>> original) {
        boolean friends = FriendManager.hasFriends();
        var window = MinecraftClient.getInstance().getWindow();
        boolean sortPing = ModuleManager.SHIFT_TAB.isEnabled() && (InputUtil.isKeyPressed(window, GLFW.GLFW_KEY_LEFT_SHIFT)
                || InputUtil.isKeyPressed(window, GLFW.GLFW_KEY_RIGHT_SHIFT));
        if (!friends && !sortPing) return original.call(entries, limit);
        return original.call(entries.sorted(Comparator.comparingInt(entry -> {
            if (FriendManager.isFriend(entry.getProfile().name())) return Integer.MIN_VALUE;
            if (!sortPing) return 0;
            int latency = entry.getLatency();
            return latency < 0 ? Integer.MAX_VALUE : latency;
        })), limit);
    }
}
