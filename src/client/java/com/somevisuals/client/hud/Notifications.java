package com.somevisuals.client.hud;

import com.somevisuals.client.gui.Theme;
import com.somevisuals.client.module.Module;
import com.somevisuals.client.module.ModuleManager;
import com.somevisuals.client.render.Render2D;
import com.somevisuals.client.render.font.Fonts;
import com.somevisuals.client.util.Anim;
import net.minecraft.client.gui.DrawContext;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public final class Notifications {

    public static final float CARD_W = 116f;
    public static final float CARD_H = 24f;
    private static final float GAP = 4f;
    private static final int MAX = 5;
    private static final List<Entry> ENTRIES = new ArrayList<>();

    private static final class Entry {
        final String title;
        final boolean enabled;
        final long start = System.currentTimeMillis();
        final Anim show = new Anim(0f, 9f).to(1f);
        final Anim offset = new Anim(14f);
        boolean placed;
        boolean leaving;

        Entry(String title, boolean enabled) {
            this.title = title;
            this.enabled = enabled;
        }

        void leave() {
            if (leaving) return;
            leaving = true;
            show.to(0f);
        }
    }

    private Notifications() {
    }

    public static void onToggle(Module module) {
        if (!ModuleManager.NOTIFICATIONS.isEnabled()) return;
        push(module.getName(), module.isEnabled());
    }

    public static void push(String title, boolean enabled) {
        for (Entry entry : ENTRIES) {
            if (!entry.leaving && entry.title.equals(title)) entry.leave();
        }
        ENTRIES.addFirst(new Entry(title, enabled));
        int active = 0;
        for (Entry entry : ENTRIES) {
            if (!entry.leaving && ++active > MAX) entry.leave();
        }
    }

    public static boolean isEmpty() {
        return ENTRIES.isEmpty();
    }

    public static void render(DrawContext ctx, float ax, float ay, boolean right, boolean bottom) {
        long now = System.currentTimeMillis();
        long duration = (long) (ModuleManager.NOTIFICATIONS.duration.get() * 1000f);
        float stack = 0f;
        float prev = Render2D.alpha();

        Iterator<Entry> it = ENTRIES.iterator();
        while (it.hasNext()) {
            Entry entry = it.next();
            if (now - entry.start > duration) entry.leave();
            float a = entry.show.get();
            if (entry.leaving && a < 0.01f) {
                it.remove();
                continue;
            }
            float e = Anim.easeOutCubic(a);

            if (!entry.placed) {
                entry.offset.snap(stack);
                entry.placed = true;
            }
            float off = entry.offset.to(stack).get();
            stack += (CARD_H + GAP) * e;

            float cy = bottom ? ay - off : ay + off;
            float cx = ax + (1f - e) * 8f * (right ? 1f : -1f);

            Render2D.setAlpha(prev * e);
            HudDraw.card(ctx, cx, cy, CARD_W, CARD_H, 6f);
            float tx = cx + HudDraw.PAD_X;
            float barW = CARD_W - 2 * HudDraw.PAD_X;
            Fonts.SEMIBOLD.drawCentered(ctx, Fonts.SEMIBOLD.trim(entry.title, 7f, barW), tx, cy + 8, 7f, HudDraw.TEXT);
            Fonts.REGULAR.drawCentered(ctx, entry.enabled ? "Модуль включён" : "Модуль выключен", tx, cy + 16, 5.8f, HudDraw.LABEL);

            float left = 1f - Math.min(1f, (now - entry.start) / (float) duration);
            Render2D.rect(ctx, tx, cy + CARD_H - 2.5f, barW, .7f, .35f, 0x15FFFFFF);
            if (left > 0) Render2D.rect(ctx, tx, cy + CARD_H - 2.5f, barW * left, .7f, .35f, Theme.accent(.65f));
        }
        Render2D.setAlpha(prev);
    }
}
