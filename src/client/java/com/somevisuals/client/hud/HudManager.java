package com.somevisuals.client.hud;

import com.somevisuals.client.SomeVisualsClient;
import com.somevisuals.client.hud.widget.ArmorHudWidget;
import com.somevisuals.client.hud.widget.CombatHudWidget;
import com.somevisuals.client.hud.widget.CoordinatesWidget;
import com.somevisuals.client.hud.widget.ModuleListWidget;
import com.somevisuals.client.hud.widget.NotificationsWidget;
import com.somevisuals.client.hud.widget.TotemWidget;
import com.somevisuals.client.hud.widget.TargetHudWidget;
import com.somevisuals.client.hud.widget.WatermarkWidget;
import com.somevisuals.client.hud.widget.ExtraWidgets;
import com.somevisuals.client.module.ModuleManager;
import com.somevisuals.client.render.BlurEffect;
import com.somevisuals.client.render.Render2D;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.render.RenderTickCounter;
import net.minecraft.util.Identifier;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

public final class HudManager {

    private static final List<HudWidget> WIDGETS = new ArrayList<>();

    public static final WatermarkWidget WATERMARK = add(new WatermarkWidget());
    public static final ModuleListWidget MODULES = add(new ModuleListWidget());
    public static final CoordinatesWidget COORDINATES = add(new CoordinatesWidget());
    public static final ArmorHudWidget ARMOR = add(new ArmorHudWidget());
    public static final NotificationsWidget NOTIFICATIONS = add(new NotificationsWidget());
    public static final TotemWidget TOTEMS = add(new TotemWidget());
    public static final ExtraWidgets.Keys KEYS = add(new ExtraWidgets.Keys());
    public static final ExtraWidgets.Sprint SPRINT = add(new ExtraWidgets.Sprint());
    public static final TargetHudWidget TARGET = add(new TargetHudWidget());
    public static final ExtraWidgets.Death DEATH = add(new ExtraWidgets.Death());
    public static final ExtraWidgets.Potions POTIONS = add(new ExtraWidgets.Potions());
    public static final ExtraWidgets.Inventory INVENTORY = add(new ExtraWidgets.Inventory());
    public static final ExtraWidgets.Cooldowns COOLDOWNS = add(new ExtraWidgets.Cooldowns());
    public static final ExtraWidgets.Media MEDIA = add(new ExtraWidgets.Media());
    public static final ModuleListWidget BINDS = add(new ModuleListWidget(true));
    public static final CombatHudWidget HIT_COUNTER = add(new CombatHudWidget(false));
    public static final CombatHudWidget MACE = add(new CombatHudWidget(true));
    public static final VanillaHudAnchor BOSS = add(new VanillaHudAnchor(true));
    public static final VanillaHudAnchor SIDEBAR = add(new VanillaHudAnchor(false));

    public static void onAttack(net.minecraft.entity.Entity attacker, net.minecraft.entity.Entity target) {
        HIT_COUNTER.attack(target);
        if (attacker == MinecraftClient.getInstance().player && target instanceof net.minecraft.entity.LivingEntity living && living != attacker) TARGET.track(living);
    }

    private HudManager() {
    }

    private static <T extends HudWidget> T add(T widget) {
        WIDGETS.add(widget);
        return widget;
    }

    public static List<HudWidget> widgets() {
        return Collections.unmodifiableList(WIDGETS);
    }

    public static void register() {
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(DEATH::tick);
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(TARGET::tick);
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(client ->
                com.somevisuals.client.utility.SystemMedia.update(client.world != null && isActive(MEDIA)));
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            MEDIA.clearCover();
            com.somevisuals.client.utility.SystemMedia.close();
        });
        HudElementRegistry.addLast(Identifier.of(SomeVisualsClient.MOD_ID, "hud"), HudManager::render);
        HudEditor.register();
    }

    static boolean isActive(HudWidget widget) {
        if (!widget.isVisible()) return false;
        if (widget instanceof VanillaHudAnchor) return HudEditor.isEditing();
        return widget == NOTIFICATIONS || widget == TOTEMS || widget == TARGET || widget == SPRINT
                || widget == HIT_COUNTER || widget == MACE || ModuleManager.HUD.isEnabled();
    }

    private static void render(DrawContext ctx, RenderTickCounter tickCounter) {
        MinecraftClient client = MinecraftClient.getInstance();
        Render2D.setPixelScale(client.getWindow().getScaleFactor());
        Render2D.setAlpha(1f);
        if (!client.options.hudHidden) com.somevisuals.client.render.DeathAndTotemEffects.drawTotem(ctx, client.world);
        float guiScale = client.getWindow().getScaleFactor();
        boolean editing = HudEditor.isEditing();
        boolean captured = false;
        float sw = ctx.getScaledWindowWidth(), sh = ctx.getScaledWindowHeight();
        for (HudWidget widget : WIDGETS) {
            if (!isActive(widget)) continue;
            widget.layout(editing);
            if (!widget.hasContent(editing) && !editing) continue;
            if (!captured && ModuleManager.HUD.blur.get()) {
                BlurEffect.capture(ctx);
                captured = true;
            }
            if (!HudEditor.isDragging(widget)) widget.place(sw, sh);
            float scale = widget.renderScale();
            Render2D.setPixelScale(guiScale * scale);
            ctx.getMatrices().pushMatrix();
            try {
                ctx.getMatrices().translate(widget.x, widget.y);
                ctx.getMatrices().scale(scale, scale);
                ctx.getMatrices().translate(-widget.x, -widget.y);
                widget.draw(ctx, editing);
            } finally {
                ctx.getMatrices().popMatrix();
            }
        }
        Render2D.setPixelScale(guiScale);
        Render2D.setAlpha(1f);
    }
}
