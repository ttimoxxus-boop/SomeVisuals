package com.somevisuals.client.mixin;

import com.somevisuals.client.module.ModuleManager;
import net.minecraft.block.ShulkerBoxBlock;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.tooltip.HoveredTooltipPositioner;
import net.minecraft.client.gui.screen.ingame.HandledScreen;
import net.minecraft.screen.slot.Slot;
import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Shadow;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.item.BlockItem;
import net.minecraft.item.ItemStack;
import net.minecraft.util.collection.DefaultedList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.somevisuals.client.gui.ShulkerGrid;

@Mixin(HandledScreen.class)
abstract class ShulkerPreviewMixin {
    @Shadow protected Slot focusedSlot;

    @Inject(method = "drawMouseoverTooltip", at = @At("HEAD"), cancellable = true)
    private void somevisuals$preview(DrawContext ctx, int x, int y, CallbackInfo ci) {
        var screen = (HandledScreen<?>) (Object) this;
        if (focusedSlot == null || !screen.getScreenHandler().getCursorStack().isEmpty()) return;
        ItemStack stack = focusedSlot.getStack();
        if (!ModuleManager.SHULKER_PREVIEW.isEnabled() || !(stack.getItem() instanceof BlockItem item)
                || !(item.getBlock() instanceof ShulkerBoxBlock)) return;
        var contents = stack.get(DataComponentTypes.CONTAINER);
        var slots = DefaultedList.ofSize(27, ItemStack.EMPTY);
        if (contents != null) contents.copyTo(slots);
        TextRenderer font = MinecraftClient.getInstance().textRenderer;
        ctx.createNewRootLayer();
        var grid = new ShulkerGrid(stack.getName().getString(), slots);
        int width = grid.getWidth(font), height = grid.getHeight(font);
        var position = HoveredTooltipPositioner.INSTANCE.getPosition(ctx.getScaledWindowWidth(), ctx.getScaledWindowHeight(),
                x, y, width, height);
        grid.drawItems(font, position.x(), position.y(), width, height, ctx);
        ci.cancel();
    }
}
