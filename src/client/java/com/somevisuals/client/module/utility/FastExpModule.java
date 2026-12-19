package com.somevisuals.client.module.utility;

import com.somevisuals.client.module.Category;
import com.somevisuals.client.module.Module;
import com.somevisuals.client.module.setting.BooleanSetting;
import com.somevisuals.client.module.setting.NumberSetting;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;

public final class FastExpModule extends Module {

    private final NumberSetting speed = add(new NumberSetting("Пузырьков в секунду", 20f, 1f, 40f, 1f));
    private final BooleanSetting keepOne = add(new BooleanSetting("Оставлять 1 пузырёк", false));
    private long nextThrow;

    public FastExpModule() {
        super("Fast Exp", "Быстро бросает пузырьки опыта из руки", Category.UTILITIES);
    }

    @Override
    protected void onDisable() {
        nextThrow = 0;
    }

    public void tick(MinecraftClient client) {
        ClientPlayerEntity player = client.player;
        if (!isEnabled() || player == null || client.world == null || client.interactionManager == null
                || client.currentScreen != null || !client.mouse.isCursorLocked() || !client.isWindowFocused()
                || !player.isAlive() || player.isSpectator()) {
            nextThrow = 0;
            return;
        }
        if (!canThrow(player)) {
            nextThrow = 0;
            return;
        }
        long now = System.nanoTime();
        if (nextThrow == 0) nextThrow = now;
        if (now < nextThrow) return;
        double interval = 1_000_000_000.0 / Math.max(1f, speed.get());
        int guard = 0;
        while (now >= nextThrow && guard++ < 4) {
            if (!canThrow(player)) {
                nextThrow = 0;
                break;
            }
            ActionResult result = client.interactionManager.interactItem(player, Hand.MAIN_HAND);
            if (!(result instanceof ActionResult.Success success)) {
                nextThrow = now + (long) interval;
                break;
            }
            if (success.swingSource() == ActionResult.SwingSource.CLIENT) player.swingHand(Hand.MAIN_HAND);
            nextThrow += (long) interval;
        }
        if (nextThrow > now + (long) interval) nextThrow = now + (long) interval;
    }

    private boolean canThrow(ClientPlayerEntity player) {
        ItemStack stack = player.getMainHandStack();
        return stack.isOf(Items.EXPERIENCE_BOTTLE) && (!keepOne.get() || stack.getCount() > 1);
    }
}
