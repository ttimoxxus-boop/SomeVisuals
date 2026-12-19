package com.somevisuals.client.mixin;

import com.somevisuals.client.module.ModuleManager;
import com.somevisuals.client.utility.InventoryLayout;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.screen.ScreenHandler;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(HandledScreen.class)
abstract class InventoryLayoutMixin {
    @Shadow @Final protected ScreenHandler handler;

    @Inject(method = "drawSlots", at = @At("RETURN"))
    private void somevisuals$highlight(DrawContext ctx, int mouseX, int mouseY, CallbackInfo ci) {
        if (!ModuleManager.INVENTORY_MANAGER.isEnabled() || !InventoryLayout.hasLayout()) return;
        ctx.createNewRootLayer();
        for (var slot : handler.slots) if (slot.isEnabled()) InventoryLayout.highlight(ctx, slot);
    }
}
