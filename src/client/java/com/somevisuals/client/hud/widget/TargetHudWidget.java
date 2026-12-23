package com.somevisuals.client.hud.widget;

import com.somevisuals.client.gui.Theme;
import com.somevisuals.client.hud.HudDraw;
import com.somevisuals.client.hud.HudWidget;
import com.somevisuals.client.module.ModuleManager;
import com.somevisuals.client.render.Render2D;
import com.somevisuals.client.render.font.Fonts;
import com.somevisuals.client.utility.StreamerPrivacy;
import com.somevisuals.client.util.Anim;
import com.somevisuals.client.util.Colors;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;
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
    private float openAnim, animatedHp, damageHp;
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
            damageHp = animatedHp = Math.max(0, entity.getHealth());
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
        w = compact ? 126 : 144;
        h = compact ? 34 : ModuleManager.TARGET_HUD_STYLE.is("Карточка") ? 46 : 61;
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
        float hp = Math.max(0, target.getHealth());
        animatedHp = Anim.damp(animatedHp, hp, 23, dt);
        damageHp = Math.max(animatedHp, Anim.damp(damageHp, hp, 4, dt));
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
            drawCard(ctx, entity, editing, vis);
        } finally {
            Render2D.setAlpha(oldAlpha);
            matrices.popMatrix();
        }
    }

    private void drawCard(DrawContext ctx, LivingEntity entity, boolean editing, float vis) {
        float left = HudDraw.PAD_X, right = w - left, content = left + 31;
        HudDraw.card(ctx, x, y, w, h, HudDraw.RADIUS);
        HudDraw.inset(ctx, x + left, y + HudDraw.PAD_Y, 24, 24, 5);
        if (vis > .12f) HudDraw.head(ctx, entity, x + left, y + HudDraw.PAD_Y, 24);
        String name = entity.getName().getString();
        if (entity instanceof PlayerEntity) name = StreamerPrivacy.name(name);
        float hp = Math.max(0, entity.getHealth()), maxHp = Math.max(1, entity.getMaxHealth());
        text(ctx, Fonts.SEMIBOLD.trim(name, readableSize(8), right - content), content, 10, 8, HudDraw.TEXT);
        text(ctx, String.format(Locale.ROOT, "%.1f / %.0f HP", hp, maxHp), content, 20, 6, HudDraw.LABEL);
        float absorption = Math.clamp(entity.getAbsorptionAmount(), 0, maxHp);
        if (absorption > 0) {
            String bonus = "+" + Math.round(absorption);
            text(ctx, bonus, right - Fonts.SEMIBOLD.width(bonus, readableSize(6)), 20, 6, GOLD);
        }
        float bar = right - content, cap = maxHp + absorption;
        float fill = bar * Math.clamp((editing ? hp : animatedHp) / cap, 0, 1);
        float trail = bar * Math.clamp((editing ? hp : damageHp) / cap, 0, 1);
        float bonus = Math.min(bar - fill, bar * absorption / cap);
        Render2D.rect(ctx, x + content, y + 25, bar, 4, 2, HudDraw.TRACK);
        if (trail - fill > .1f) Render2D.rect(ctx, x + content, y + 25, trail, 4, 2, Colors.fade(0xFFFF827A, .65f));
        if (fill > 0) Render2D.rect(ctx, x + content, y + 25, fill, 4, 2, Theme.accent());
        if (bonus > 0) Render2D.rect(ctx, x + content + fill, y + 25, bonus, 4, 2, GOLD);

        if (h <= 34) return;
        for (int i = 2; i < SLOTS.length; i++) {
            float slot = left + (i - 2) * 13;
            HudDraw.inset(ctx, x + slot, y + 33, 11, 9, 2);
            if (vis > .12f) HudDraw.item(ctx, entity.getEquippedStack(SLOTS[i]), x + slot + 1, y + 33, 9);
        }
        ItemStack held = entity.getOffHandStack().isOf(Items.TOTEM_OF_UNDYING) ? entity.getOffHandStack() : entity.getMainHandStack();
        if (held.isOf(Items.TOTEM_OF_UNDYING)) {
            if (vis > .12f) HudDraw.item(ctx, held, x + left + 53, y + 33, 9);
            text(ctx, "×" + held.getCount(), left + 63, 37.5f, 6, GOLD);
        }
        if (h > 46) {
            Action status = action(entity, editing);
            if (!status.stack.isEmpty() && vis > .12f) HudDraw.item(ctx, status.stack, x + left, y + 47, 9);
            text(ctx, status.label, left + (status.stack.isEmpty() ? 0 : 13), 51.5f, 6.5f, HudDraw.LABEL);
            String distance = String.format(Locale.ROOT, "%.1f м", Math.sqrt(MinecraftClient.getInstance().player.squaredDistanceTo(entity)));
            text(ctx, distance, right - Fonts.SEMIBOLD.width(distance, readableSize(6.5f)), 51.5f, 6.5f, HudDraw.LABEL);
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
