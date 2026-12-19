package com.somevisuals.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.somevisuals.client.hud.HudManager;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.scoreboard.ScoreboardObjective;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import net.minecraft.text.Text;
import com.somevisuals.client.utility.StreamerPrivacy;

@Mixin(InGameHud.class)
abstract class VanillaHudPositionMixin {
    @WrapMethod(method = "renderBossBarHud")
    private void somevisuals$boss(DrawContext ctx, RenderTickCounter counter, Operation<Void> original) {
        HudManager.BOSS.renderAtOffset(ctx, () -> original.call(ctx, counter));
    }

    @WrapMethod(method = "renderScoreboardSidebar(Lnet/minecraft/client/gui/DrawContext;Lnet/minecraft/scoreboard/ScoreboardObjective;)V")
    private void somevisuals$sidebar(DrawContext ctx, ScoreboardObjective objective, Operation<Void> original) {
        HudManager.SIDEBAR.renderAtOffset(ctx, () -> original.call(ctx, objective));
    }

    @ModifyArg(method = "renderScoreboardSidebar(Lnet/minecraft/client/gui/DrawContext;Lnet/minecraft/scoreboard/ScoreboardObjective;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/DrawContext;drawText(Lnet/minecraft/client/font/TextRenderer;Lnet/minecraft/text/Text;IIIZ)V"), index = 1)
    private Text somevisuals$privateScoreboard(Text text) { return StreamerPrivacy.text(text); }
}
