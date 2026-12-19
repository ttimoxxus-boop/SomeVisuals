package com.somevisuals.client.hud.widget;

import com.somevisuals.client.gui.Theme;
import com.somevisuals.client.hud.HudDraw;
import com.somevisuals.client.hud.HudWidget;
import com.somevisuals.client.module.ModuleManager;
import com.somevisuals.client.render.Render2D;
import com.somevisuals.client.render.font.Fonts;
import com.somevisuals.client.util.Anim;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.Items;

public final class CombatHudWidget extends HudWidget {
    private static final long WINDOW = 2_500_000_000L;
    private final boolean mace;
    private LivingEntity target;
    private long lastHit;
    private int hits;
    private boolean show;
    private float progress;
    private String label;
    private final Anim visibility = new Anim(0f, 13f);
    private final Anim impact = new Anim(0f, 9f);
    private int displayedHits;

    public CombatHudWidget(boolean mace) {
        super(mace ? "mace_helper" : "hit_counter", mace ? "Mace Helper" : "Hit Counter", mace ? .62f : .38f, .68f);
        this.mace = mace;
    }

    public void attack(Entity entity) {
        if (!isVisible() || !(entity instanceof LivingEntity living) || !living.isAlive()
                || ModuleManager.COMBO_PLAYERS.get() && !(living instanceof net.minecraft.entity.player.PlayerEntity)) {
            reset();
            return;
        }
        long now = System.nanoTime();
        hits = living == target && now - lastHit < WINDOW ? hits + 1 : 1;
        target = living;
        lastHit = now;
        impact.snap(1).to(0);
    }

    public void reset() {
        target = null;
        hits = 0;
    }

    @Override public boolean isVisible() { return (mace ? ModuleManager.MACE_HELPER : ModuleManager.HIT_COUNTER).isEnabled(); }
    @Override public void setVisible(boolean visible) { (mace ? ModuleManager.MACE_HELPER : ModuleManager.HIT_COUNTER).setEnabled(visible); }

    @Override protected void layout(boolean editing) {
        var client = MinecraftClient.getInstance();
        var player = client.player;
        if (mace) {
            show = player != null && player.getMainHandStack().isOf(Items.MACE);
            progress = show ? player.getAttackCooldownProgress(0) : .75f;
            label = "Булава: " + Math.round(progress * 100) + "%";
            if (show && player.fallDistance > 1.5) label += " · падение";
        } else {
            progress = Math.clamp(1 - (System.nanoTime() - lastHit) / (float) WINDOW, 0, 1);
            show = target != null && target.getEntityWorld() == client.world && progress > 0;
            if (show) displayedHits = hits;
            visibility.to(show).get();
            w = h = 39;
            return;
        }
        w = Math.max(64, Fonts.SEMIBOLD.width(label, 7) + 12);
        h = 21;
    }

    @Override protected boolean hasContent(boolean editing) { return show || editing || !mace && visibility.get() > .015f; }

    @Override protected void draw(DrawContext ctx, boolean editing) {
        if (!mace) {
            float old = Render2D.alpha();
            float fade = editing ? 1 : visibility.get();
            float pulse = editing ? 0 : impact.get();
            var matrices = ctx.getMatrices();
            matrices.pushMatrix();
            matrices.translate(0, (1 - fade) * 5);
            Render2D.setAlpha(old * fade);
            try {
                float cx = x + w / 2, cy = y + h / 2;
                Render2D.circle(ctx, cx, cy, 19, 0xE0171823);
                Render2D.circleOutline(ctx, cx, cy, 17, 1.7f, Theme.TRACK);
                if (pulse > .01f) Render2D.circleOutline(ctx, cx, cy, 18 + (1 - pulse) * 5, 1, Theme.accent(pulse * .35f));
                String count = "×" + (editing && !show ? Math.max(3, displayedHits) : displayedHits);
                float size = 12 + pulse * 3;
                Fonts.SEMIBOLD.drawCentered(ctx, count, cx - Fonts.SEMIBOLD.width(count, size) / 2, cy, size, Theme.accent());
                float fill = editing && !show ? .7f : progress;
                int segments = Math.round(fill * 64);
                for (int i = 0; i < segments; i++) {
                    double a = i * Math.TAU / 64 - Math.PI / 2;
                    Render2D.circle(ctx, cx + (float) Math.cos(a) * 17, cy + (float) Math.sin(a) * 17, .95f,
                            com.somevisuals.client.util.Colors.lerp(Theme.accent(), Theme.accent2(), i / 64f));
                }
            } finally {
                Render2D.setAlpha(old);
                matrices.popMatrix();
            }
            return;
        }
        HudDraw.glass(ctx, x, y, w, h, 5);
        Fonts.SEMIBOLD.drawCentered(ctx, label, x + 6, y + 8, 7, Theme.TEXT);
        Render2D.rect(ctx, x + 6, y + 15, (w - 12) * progress, 2, 1, Theme.accent());
    }
}
