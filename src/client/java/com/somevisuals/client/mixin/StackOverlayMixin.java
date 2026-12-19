package com.somevisuals.client.mixin;

import com.somevisuals.client.hud.HudDraw;
import com.somevisuals.client.module.ModuleManager;
import com.somevisuals.client.render.Render2D;
import com.somevisuals.client.render.font.Fonts;
import net.minecraft.client.font.TextRenderer;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.item.ItemStack;
import net.minecraft.component.DataComponentTypes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(DrawContext.class)
abstract class StackOverlayMixin {
    @Inject(method = "drawStackOverlay(Lnet/minecraft/client/font/TextRenderer;Lnet/minecraft/item/ItemStack;IILjava/lang/String;)V", at = @At("TAIL"))
    private void somevisuals$stack(TextRenderer renderer, ItemStack stack, int x, int y, String count, CallbackInfo ci) {
        var settings = ModuleManager.ITEMS;
        if (stack.isEmpty()) return;
        var ctx = (DrawContext) (Object) this;
        var equipment = stack.get(DataComponentTypes.EQUIPPABLE);
        if (ModuleManager.ARMOR_COLOR.isEnabled() && ModuleManager.ARMOR_DURABILITY.get() && equipment != null
                && equipment.slot().isArmorSlot() && stack.isDamageable()) {
            float fraction = HudDraw.durabilityPercent(stack) / 100f;
            Render2D.rect(ctx, x + 2, y + 13, 12, 2, 0, 0xDD15151B);
            if (fraction > 0) Render2D.gradientH(ctx, x + 2, y + 13, 12 * fraction, 1, 0,
                    ModuleManager.ARMOR_START.get(), ModuleManager.ARMOR_END.get());
        }
        if (!settings.active()) return;
        var stored = stack.get(DataComponentTypes.STORED_ENCHANTMENTS);
        if (settings.enchanted.get() && (stack.hasEnchantments() || stored != null && !stored.isEmpty())) {
            Render2D.outline(ctx, x, y, 16, 16, 2, .8f, settings.tint.get());
        }
        if (settings.percent.get()) {
            int percent = HudDraw.durabilityPercent(stack);
            if (percent < 0) return;
            String label = percent + "%";
            float width = Fonts.SEMIBOLD.width(label, 4.6f);
            int color = percent <= 15 ? 0xFFFF9C96 : 0xFFFFFFFF;
            Render2D.rect(ctx, x, y, width + 3, 6.5f, 1.5f, 0xD0121318);
            Fonts.SEMIBOLD.drawCentered(ctx, label, x + 1.5f, y + 3.25f, 4.6f, color);
        }
    }
}
