package com.somevisuals.client.hud.widget;

import com.somevisuals.client.gui.Theme;
import com.somevisuals.client.hud.HudDraw;
import com.somevisuals.client.hud.HudWidget;
import com.somevisuals.client.module.ModuleManager;
import com.somevisuals.client.render.Render2D;
import com.somevisuals.client.render.font.Fonts;
import com.somevisuals.client.utility.StreamerPrivacy;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.entity.projectile.ProjectileEntity;
import net.minecraft.entity.projectile.thrown.EnderPearlEntity;
import net.minecraft.entity.projectile.thrown.SplashPotionEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.util.Hand;

import java.util.Locale;

public final class TargetHudWidget extends HudWidget {
    private static final int GOLD = 0xFFFFCF65;
    private static final Action PEARL = new Action(new ItemStack(Items.ENDER_PEARL), "Кидает пёрл");
    private static final Action SPLASH = new Action(new ItemStack(Items.SPLASH_POTION), "Кидает зелье");
    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND,
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    private LivingEntity target;
    private long lastHitMs, lastFrameNs, throwUntil;
    private float openAnim, animatedHp;
    private int lastSwingTick = -1;
    private Action thrown;

    public TargetHudWidget() { super("target", "Target HUD", .5f, .64f); }

    @Override protected float minScale() { return .3f; }

    @Override public boolean isVisible() { return ModuleManager.TARGET_HUD.isEnabled(); }
    @Override public void setVisible(boolean value) { ModuleManager.TARGET_HUD.setEnabled(value); }

    public void track(LivingEntity entity) {
        var client = MinecraftClient.getInstance();
        if (!isVisible() || client.player == null || entity == client.player || !entity.isAlive() || entity.isRemoved()
                || entity.isInvisible() || entity.isSpectator() || entity.getEntityWorld() != client.world
                || !client.player.canSee(entity)) return;
        if (target != entity) {
            if (target == null) lastFrameNs = System.nanoTime();
            target = entity;
            animatedHp = Math.max(0, entity.getHealth());
            thrown = null;
            throwUntil = 0;
            lastSwingTick = -1;
        }
        lastHitMs = System.currentTimeMillis();
    }

    public void tick(MinecraftClient client) {
        if (!isVisible() || client.world == null || client.player == null || target != null && target.getEntityWorld() != client.world) {
            target = null;
            openAnim = 0;
            return;
        }
        if (!active(System.currentTimeMillis()) || target.isInvisible() || !client.player.canSee(target)) return;
        long now = System.currentTimeMillis();
        int swingTick = target.handSwinging ? target.handSwingTicks : -1;
        if (swingTick >= 0 && (lastSwingTick < 0 || swingTick < lastSwingTick)) {
            var main = target.getMainHandStack();
            var off = target.getOffHandStack();
            Action action = throwable(target.preferredHand == Hand.OFF_HAND ? off : main);
            if (action == null) action = throwable(target.preferredHand == Hand.OFF_HAND ? main : off);
            if (action != null) remember(action, now);
        }
        lastSwingTick = swingTick;
        for (var entity : client.world.getEntities()) {
            if (!(entity instanceof EnderPearlEntity || entity instanceof SplashPotionEntity) || entity.age > 2
                    || entity.squaredDistanceTo(target) > 25 || ((ProjectileEntity) entity).getOwner() != target) continue;
            remember(entity instanceof EnderPearlEntity ? PEARL : SPLASH, now);
        }
    }

    private static Action throwable(ItemStack stack) {
        if (stack.isOf(Items.ENDER_PEARL)) return PEARL;
        if (stack.isOf(Items.SPLASH_POTION)) return SPLASH;
        return null;
    }

    private void remember(Action action, long now) {
        thrown = action;
        throwUntil = now + 700;
    }

    private boolean active(long now) {
        return target != null && target.isAlive() && !target.isRemoved() && now - lastHitMs < 5000;
    }

    @Override protected void layout(boolean editing) {
        boolean compact = ModuleManager.TARGET_HUD_STYLE.is("Компактный");
        w = compact ? 130 : 145;
        h = compact ? 33 : 78;
        long nowNs = System.nanoTime();
        float dt = Math.min((nowNs - lastFrameNs) / 1_000_000_000f, .05f);
        lastFrameNs = nowNs;
        if (target == null) return;
        if (active(System.currentTimeMillis())) {
            openAnim = Math.min(1, openAnim + dt / .18f);
        } else {
            openAnim = Math.max(0, openAnim - dt / .25f);
            if (openAnim == 0) {
                target = null;
                return;
            }
        }
        animatedHp += (Math.max(0, target.getHealth()) - animatedHp) * (1f - (float) Math.exp(-dt * 12));
    }

    private float visibility() { return openAnim * openAnim * (3f - 2f * openAnim); }

    @Override protected boolean hasContent(boolean editing) {
        var client = MinecraftClient.getInstance();
        return editing || target != null && visibility() > .01f && client.player != null
                && target.getEntityWorld() == client.world && !target.isInvisible() && client.player.canSee(target);
    }

    @Override protected void draw(DrawContext ctx, boolean editing) {
        var client = MinecraftClient.getInstance();
        LivingEntity entity = editing ? client.player : target;
        if (entity == null) return;
        float vis = editing ? 1 : visibility();
        float size = .90f + .10f * vis;
        float oldAlpha = Render2D.alpha();
        var matrices = ctx.getMatrices();
        matrices.pushMatrix();
        matrices.translate(x + w / 2, y + h / 2);
        matrices.scale(size, size);
        matrices.translate(-x - w / 2, -y - h / 2);
        Render2D.setAlpha(oldAlpha * vis);
        try {
            if (ModuleManager.TARGET_HUD_STYLE.is("Компактный")) drawCompact(ctx, entity, editing);
            else drawCard(ctx, entity, editing, vis);
        } finally {
            Render2D.setAlpha(oldAlpha);
            matrices.popMatrix();
        }
    }

    private void drawCompact(DrawContext ctx, LivingEntity entity, boolean editing) {
        HudDraw.glass(ctx, x, y, w, h, 6);
        Render2D.rect(ctx, x + 7, y + 5, 16, 16, 4, Theme.TRACK);
        HudDraw.head(ctx, entity, x + 8, y + 6, 14);
        String name = entity.getName().getString();
        if (entity instanceof PlayerEntity) name = StreamerPrivacy.name(name);
        String hp = Math.round(Math.max(0, entity.getHealth())) + " HP";
        float hpWidth = Fonts.SEMIBOLD.width(hp, readableSize(7));
        text(ctx, Fonts.SEMIBOLD.trim(name, readableSize(7.5f), w - 39 - hpWidth), 28, 13, 7.5f, Theme.TEXT);
        text(ctx, hp, w - 7 - hpWidth, 13, 7, Theme.accent());
        float bar = w - 14;
        float filled = bar * Math.clamp((editing ? entity.getHealth() : animatedHp) / Math.max(1, entity.getMaxHealth()), 0, 1);
        Render2D.rect(ctx, x + 7, y + 25, bar, 3, 1.5f, Theme.TRACK);
        if (filled > 0) Render2D.gradientH(ctx, x + 7, y + 25, filled, 3, 1.5f, Theme.accent(), Theme.accent2());
    }

    private void drawCard(DrawContext ctx, LivingEntity entity, boolean editing, float vis) {
        HudDraw.glass(ctx, x, y, w, h, 7);
        Render2D.rect(ctx, x + 6, y + 8, 31, 31, 5, Theme.TRACK);
        if (entity instanceof AbstractClientPlayerEntity) {
            HudDraw.head(ctx, entity, x + 8, y + 10, 27);
        } else if (vis > .12f) {
            float inset = 13.5f * (1 - vis);
            HudDraw.head(ctx, entity, x + 8 + inset, y + 10 + inset, 27 * vis);
        }
        String name = entity.getName().getString();
        if (entity instanceof PlayerEntity) name = StreamerPrivacy.name(name);
        String distance = String.format(Locale.ROOT, "%.1f м", Math.sqrt(MinecraftClient.getInstance().player.squaredDistanceTo(entity)));
        float distanceWidth = Fonts.SEMIBOLD.width(distance, readableSize(7.2f));
        text(ctx, Fonts.SEMIBOLD.trim(name, readableSize(8.4f), w - 53 - distanceWidth), 43, 11, 8.4f, Theme.TEXT);
        text(ctx, distance, w - 6 - distanceWidth, 11, 7.2f, Theme.TEXT_DIM);

        float hp = Math.max(0, entity.getHealth()), maxHp = Math.max(1, entity.getMaxHealth());
        float absorption = Math.max(0, entity.getAbsorptionAmount());
        String health = String.format(Locale.ROOT, "%.1f / %.1f", hp, maxHp);
        text(ctx, health, 43, 23, 6.3f, Theme.TEXT_DIM);
        if (absorption > 0) {
            String gold = String.format(Locale.ROOT, "+ %.1f ❤", absorption);
            float badge = Fonts.SEMIBOLD.width(gold, 6.3f) + 8;
            Render2D.rect(ctx, x + w - 7 - badge, y + 17.5f, badge, 11, 3, 0x32FFCF65);
            text(ctx, gold, w - 3 - badge, 23, 6.3f, GOLD);
        }

        float bar = w - 50;
        float denominator = maxHp + Math.min(absorption, maxHp);
        float filled = bar * Math.clamp((editing ? hp : animatedHp) / denominator, 0, 1);
        float goldWidth = Math.min(bar - filled, bar * absorption / denominator);
        Render2D.rect(ctx, x + 43, y + 32, bar, 5, 2, Theme.TRACK);
        if (filled > 0) Render2D.gradientH(ctx, x + 43, y + 32, filled, 5, 2, Theme.accent(), Theme.accent2());
        if (goldWidth > 0) Render2D.rect(ctx, x + 43 + filled, y + 32, goldWidth, 5, 2, GOLD);

        Action status = action(entity, editing);
        Render2D.rect(ctx, x + 6, y + 44, w - 12, 13, 4, Theme.TRACK);
        if (!status.stack.isEmpty() && vis > .12f) HudDraw.item(ctx, status.stack, x + 9, y + 45, 11 * vis);
        text(ctx, status.label, status.stack.isEmpty() ? 10 : 23, 50.5f, 6.3f, Theme.TEXT_DIM);
        for (int i = 0; i < SLOTS.length; i++) {
            float slotX = x + 7 + i * 14;
            Render2D.rect(ctx, slotX, y + 61, 12, 12, 3, Theme.TRACK);
            if (vis > .12f) HudDraw.item(ctx, entity.getEquippedStack(SLOTS[i]), slotX + 1, y + 62, 10 * vis);
        }
    }

    private Action action(LivingEntity entity, boolean editing) {
        if (entity.isUsingItem()) {
            ItemStack stack = entity.getActiveItem();
            if (stack.isOf(Items.ENCHANTED_GOLDEN_APPLE)) return new Action(stack, "Ест чарку");
            if (stack.isOf(Items.GOLDEN_APPLE)) return new Action(stack, "Ест гэпл");
            if (stack.isOf(Items.POTION)) return new Action(stack, "Пьёт зелье");
            if (stack.isOf(Items.SHIELD)) return new Action(stack, "В щите");
            if (stack.isOf(Items.BOW) || stack.isOf(Items.CROSSBOW) || stack.isOf(Items.TRIDENT)) return new Action(stack, "Натягивает");
            if (stack.contains(DataComponentTypes.FOOD)) return new Action(stack, "Ест");
        }
        if (!editing && thrown != null && System.currentTimeMillis() < throwUntil) return thrown;
        return new Action(ItemStack.EMPTY, "Нет действия");
    }

    private void text(DrawContext ctx, String label, float dx, float dy, float size, int color) {
        Fonts.SEMIBOLD.drawCentered(ctx, label, x + dx, y + dy, readableSize(size), color);
    }

    private float readableSize(float size) { return Math.max(size, 8f / Render2D.pixelScale()); }

    private record Action(ItemStack stack, String label) {}
}
