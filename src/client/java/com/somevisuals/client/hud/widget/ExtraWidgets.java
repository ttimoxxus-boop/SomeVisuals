package com.somevisuals.client.hud.widget;

import com.somevisuals.client.gui.Theme;
import com.somevisuals.client.gui.component.BindComponent;
import com.somevisuals.client.hud.HudDraw;
import com.somevisuals.client.hud.HudWidget;
import com.somevisuals.client.module.ModuleManager;
import com.somevisuals.client.module.setting.BooleanSetting;
import com.somevisuals.client.render.Render2D;
import com.somevisuals.client.render.font.Fonts;
import com.somevisuals.client.util.Anim;
import com.somevisuals.client.util.Colors;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.RenderPipelines;
import net.minecraft.client.gui.DrawContext;
import net.minecraft.client.gui.hud.InGameHud;
import net.minecraft.client.gui.screen.DeathScreen;
import net.minecraft.client.util.InputUtil;
import org.lwjgl.glfw.GLFW;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import com.somevisuals.client.mixin.CooldownAccess;
import com.somevisuals.client.utility.SystemMedia;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.registry.RegistryKey;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

public final class ExtraWidgets {
    private ExtraWidgets() {}

    private abstract static class Panel extends HudWidget {
        private final BooleanSetting toggle;
        Panel(String id, BooleanSetting toggle, float fx, float fy) {
            super(id, toggle.getName(), fx, fy);
            this.toggle = toggle;
        }
        @Override public boolean isVisible() { return toggle.get(); }
        @Override public void setVisible(boolean value) { toggle.set(value); }
        void text(DrawContext ctx, String value, float dx, float dy, int color) {
            Fonts.SEMIBOLD.drawCentered(ctx, value, x + dx, y + dy, 6.3f, color);
        }
    }

    public static final class Keys extends Panel {
        private final ArrayDeque<Long> left = new ArrayDeque<>(), right = new ArrayDeque<>();
        private final Anim[] presses = {new Anim(20f), new Anim(20f), new Anim(20f), new Anim(20f),
                new Anim(20f), new Anim(20f), new Anim(20f)};
        public Keys() { super("keystrokes", ModuleManager.HUD.keys, 0, .7f); }
        public void click(int button) {
            if (!isVisible() || button < 0 || button > 1) return;
            var queue = button == 0 ? left : right;
            if (queue.size() >= 256) queue.removeFirst();
            queue.addLast(System.nanoTime());
        }
        @Override protected void layout(boolean editing) {
            w = 82; h = 74;
            long cutoff = System.nanoTime() - 1_000_000_000L;
            while (!left.isEmpty() && left.peekFirst() <= cutoff) left.removeFirst();
            while (!right.isEmpty() && right.peekFirst() <= cutoff) right.removeFirst();
        }
        private void key(DrawContext ctx, int index, String name, float dx, float dy, float width, boolean down) {
            float pressed = presses[index].to(down).get();
            Render2D.rect(ctx, x + dx, y + dy, width, 15, 3, Colors.lerp(0x17FFFFFF, Theme.accent(.72f), pressed));
            name = Fonts.SEMIBOLD.trim(name, 6.3f, width - 4);
            text(ctx, name, dx + (width - Fonts.SEMIBOLD.width(name, 6.3f)) / 2, dy + 7.5f, Theme.TEXT);
        }
        private String label(net.minecraft.client.option.KeyBinding binding) {
            return BindComponent.keyName(binding.getBoundKeyTranslationKey());
        }
        @Override protected void draw(DrawContext ctx, boolean editing) {
            var o = MinecraftClient.getInstance().options;
            HudDraw.glass(ctx, x, y, w, h, 6);
            key(ctx, 0, label(o.forwardKey), 29, 4, 24, o.forwardKey.isPressed());
            key(ctx, 1, label(o.leftKey), 4, 21, 23, o.leftKey.isPressed());
            key(ctx, 2, label(o.backKey), 29, 21, 24, o.backKey.isPressed());
            key(ctx, 3, label(o.rightKey), 55, 21, 23, o.rightKey.isPressed());
            key(ctx, 4, label(o.jumpKey), 4, 38, 74, o.jumpKey.isPressed());
            key(ctx, 5, "L " + left.size() + " CPS", 4, 55, 36, o.attackKey.isPressed());
            key(ctx, 6, "R " + right.size() + " CPS", 42, 55, 36, o.useKey.isPressed());
        }
    }

    public static final class Sprint extends Panel {
        public Sprint() { super("sprint", ModuleManager.AUTO_SPRINT.status, .03f, .55f); }

        @Override public boolean isVisible() { return ModuleManager.AUTO_SPRINT.isEnabled() && super.isVisible(); }

        @Override protected void layout(boolean editing) { w = 55; h = 16; }

        @Override protected boolean hasContent(boolean editing) {
            var player = MinecraftClient.getInstance().player;
            return editing || player != null && player.isSprinting();
        }

        @Override protected void draw(DrawContext ctx, boolean editing) {
            HudDraw.glass(ctx, x, y, w, h, 5);
            Render2D.circle(ctx, x + 7, y + 8, 1.7f, Theme.accent());
            text(ctx, "Спринт", 13, 8, Theme.TEXT);
        }
    }

    public static final class Potions extends Panel {
        private final List<StatusEffectInstance> effects = new ArrayList<>();
        private final java.util.Map<net.minecraft.entity.effect.StatusEffect, StatusEffectInstance> retained = new java.util.LinkedHashMap<>();
        private final java.util.Map<net.minecraft.entity.effect.StatusEffect, Anim> alpha = new java.util.HashMap<>();
        private net.minecraft.entity.player.PlayerEntity owner;
        public Potions() { super("potions", ModuleManager.HUD.potions, 0, .25f); }
        @Override protected void layout(boolean editing) {
            var player = MinecraftClient.getInstance().player;
            if (player != owner) { owner = player; retained.clear(); alpha.clear(); }
            var active = new java.util.HashSet<net.minecraft.entity.effect.StatusEffect>();
            if (player != null) for (var effect : player.getStatusEffects()) {
                var type = effect.getEffectType().value();
                active.add(type);
                retained.put(type, effect);
                alpha.computeIfAbsent(type, key -> new Anim(12f));
            }
            retained.keySet().removeIf(type -> {
                boolean visible = active.contains(type);
                if (alpha.get(type).to(visible).get() >= .015f || visible) return false;
                alpha.remove(type);
                return true;
            });
            effects.clear();
            effects.addAll(retained.values());
             w = 130; h = 17 + 14 * Math.max(1, Math.max(effects.size(), alpha.size()));
        }
        @Override protected boolean hasContent(boolean editing) { return editing || !effects.isEmpty(); }
        @Override protected void draw(DrawContext ctx, boolean editing) {
            if (!hasContent(editing)) return;
            HudDraw.glass(ctx,x,y,w,h,6);
            text(ctx, "Эффекты", 7, 8, Theme.accent());
            Render2D.rect(ctx, x + 6, y + 15, w - 12, .5f, 0, 0x20FFFFFF);
            if (effects.isEmpty()) text(ctx, "Нет активных эффектов", 7, 23, Theme.TEXT_DIM);
            int row = 23;
             for (var effect : effects) {
                float fade = alpha.get(effect.getEffectType().value()).get();
                int seconds = Math.max(0, (effect.getDuration() + 19) / 20);
                String time = effect.isInfinite() ? "∞" : seconds / 60 + ":" + (seconds % 60 < 10 ? "0" : "") + seconds % 60;
                boolean blink = !effect.isInfinite() && seconds < 10 && System.currentTimeMillis() % 700 < 350;
                 float oldAlpha = Render2D.alpha();
                 Render2D.setAlpha(oldAlpha * fade);
                 ctx.drawGuiTexture(RenderPipelines.GUI_TEXTURED, InGameHud.getEffectTexture(effect.getEffectType()),
                         Math.round(x + 6), Math.round(y + row - 5), 10, 10, fade * oldAlpha);
                float timeWidth = Fonts.SEMIBOLD.width(time, 6.3f);
                String level = " " + (effect.getAmplifier() + 1);
                String label = Fonts.SEMIBOLD.trim(effect.getEffectType().value().getName().getString(), 6.3f,
                        w - 31 - timeWidth - Fonts.SEMIBOLD.width(level, 6.3f));
                text(ctx, label + level, 20, row, Theme.TEXT);
                 text(ctx, time, w - 7 - timeWidth, row, blink ? 0xFFFFA3A6 : Theme.TEXT_DIM);
                 Render2D.setAlpha(oldAlpha);
                row += 14;
            }
        }
    }

    public static final class Inventory extends Panel {
        public Inventory() { super("inventoryPreview", ModuleManager.HUD.inventory, .5f, .82f); }
        @Override protected void layout(boolean editing) { w = 151; h = 68; }
        @Override protected void draw(DrawContext ctx, boolean editing) {
            var player = MinecraftClient.getInstance().player;
            if (player == null) return;
            HudDraw.glass(ctx, x, y, w, h, 6);
            text(ctx, "Инвентарь", 6, 9, Theme.accent());
            var matrices = ctx.getMatrices();
            matrices.pushMatrix();
            matrices.translate(x + 4, y + 17);
            for (int i = 0; i < 27; i++) {
                int sx = i % 9 * 16, sy = i / 9 * 16;
                Render2D.rect(ctx, sx, sy, 15, 15, 3, Theme.TRACK);
                ItemStack stack = player.getInventory().getStack(9 + i);
                if (!stack.isEmpty()) {
                    ctx.drawItem(stack, sx, sy);
                    ctx.drawStackOverlay(MinecraftClient.getInstance().textRenderer, stack, sx, sy);
                }
            }
            matrices.popMatrix();
        }
    }

    public static final class Cooldowns extends Panel {
        private static final List<ItemStack> ITEMS = List.of(Items.ENDER_PEARL, Items.GOLDEN_APPLE,
                Items.ENCHANTED_GOLDEN_APPLE, Items.CHORUS_FRUIT, Items.SHIELD, Items.WIND_CHARGE, Items.FIREWORK_ROCKET)
                .stream().map(ItemStack::new).toList();
        private final List<Row> rows = new ArrayList<>();
        private record Row(ItemStack item, float seconds, float fraction) {}
        private record Used(ItemStack stack, int tick) {}
        private final java.util.Map<net.minecraft.util.Identifier, Used> recent = new java.util.LinkedHashMap<>();
        private net.minecraft.entity.player.PlayerEntity owner;
        public Cooldowns() { super("cooldowns", ModuleManager.HUD.cooldowns, 1, .41f); }

        public void remember(net.minecraft.entity.player.PlayerEntity player, ItemStack item) {
            resetOwner(player);
            var manager = player.getItemCooldownManager();
            recent.put(manager.getGroup(item), new Used(item, ((CooldownAccess) manager).somevisuals$tick()));
        }

        private void resetOwner(net.minecraft.entity.player.PlayerEntity player) {
            if (owner == player) return;
            owner = player;
            recent.clear();
        }

        @Override protected void layout(boolean editing) {
            rows.clear();
            var client = MinecraftClient.getInstance();
            resetOwner(client.player);
            if (client.player != null) {
                var manager = client.player.getItemCooldownManager();
                var data = (CooldownAccess) manager;
                float tick = client.getRenderTickCounter().getTickProgress(false);
                 var rocketCooldown = data.somevisuals$entries().get(net.minecraft.util.Identifier.ofVanilla("firework_rocket"));
                 recent.entrySet().removeIf(entry -> !data.somevisuals$entries().containsKey(entry.getKey())
                         && data.somevisuals$tick() - entry.getValue().tick() > 20
                         && !(entry.getValue().stack().isOf(Items.WIND_CHARGE) && rocketCooldown instanceof CooldownAccess.Entry rocket
                         && matchesCooldown(entry.getValue(), rocket)));
                 var candidates = new ArrayList<ItemStack>();
                 for (var used : recent.values()) candidates.add(used.stack());
                 candidates.add(client.player.getMainHandStack());
                 candidates.add(client.player.getOffHandStack());
                 candidates.addAll(ITEMS);
                 var shown = new java.util.HashSet<net.minecraft.util.Identifier>();
                 for (var item : candidates) {
                     if (item.isEmpty()) continue;
                     var group = manager.getGroup(item);
                     if (!shown.add(group)) continue;
                     var entry = data.somevisuals$entries().get(group);
                    if (entry instanceof CooldownAccess.Entry time) {
                        float remaining = Math.max(0, time.somevisuals$end() - data.somevisuals$tick() - tick);
                         if (remaining > 0) {
                             ItemStack display = item;
                             if (item.isOf(Items.FIREWORK_ROCKET)) {
                                 var wind = recent.values().stream()
                                         .filter(used -> used.stack().isOf(Items.WIND_CHARGE)
                                                  && matchesCooldown(used, time)
                                                 && !data.somevisuals$entries().containsKey(manager.getGroup(used.stack())))
                                         .findFirst().orElse(null);
                                 var rocket = recent.get(group);
                                 if (wind != null && (rocket == null || wind.tick() > rocket.tick())) display = wind.stack();
                             }
                             rows.add(new Row(display, remaining / 20, manager.getCooldownProgress(item, tick)));
                         }
                    }
                }
            }
            w = 126;
            h = 17 + 17 * Math.max(1, rows.size());
        }
        private static boolean matchesCooldown(Used used, CooldownAccess.Entry cooldown) {
            int delay = cooldown.somevisuals$start() - used.tick();
            return delay >= -1 && delay <= 12;
        }
        @Override protected boolean hasContent(boolean editing) { return editing || !rows.isEmpty(); }
        @Override protected void draw(DrawContext ctx, boolean editing) {
            HudDraw.glass(ctx, x, y, w, h, 6);
            text(ctx, "Откаты", 6, 8, Theme.accent());
            if (rows.isEmpty()) text(ctx, "Нет активных откатов", 6, 24, Theme.TEXT_DIM);
            int yRow = 17;
            for (var row : rows) {
                HudDraw.item(ctx, row.item, x + 5, y + yRow, 12);
                String time = String.format(Locale.ROOT, "%.1f с", row.seconds);
                float tw = Fonts.SEMIBOLD.width(time, 6.3f);
                text(ctx, Fonts.SEMIBOLD.trim(row.item.getName().getString(), 6.3f, 97 - tw), 21, yRow + 4, Theme.TEXT);
                text(ctx, time, w - 6 - tw, yRow + 4, Theme.TEXT_DIM);
                Render2D.rect(ctx, x + 21, y + yRow + 10, w - 27, 2, 1, Theme.TRACK);
                Render2D.gradientH(ctx, x + 21, y + yRow + 10, (w - 27) * row.fraction, 2, 1, Theme.accent(), Theme.accent2());
                yRow += 17;
            }
        }
    }

    public static final class Media extends Panel {
        private static final float BAR_LEFT = 13, BAR_WIDTH = 172, BAR_Y = 58;
        private byte[] loadedArt;
        private com.somevisuals.client.render.GpuImage cover;
        private float seekPosition;
        private long seekAt;
        private String seekTrack;
        private boolean scrubbing;
        private long unavailableAt;
        public Media() { super("mediaPlayer", ModuleManager.HUD.media, .03f, .21f); }
        @Override protected void layout(boolean editing) {
            w = 198;
            h = ModuleManager.HUD.lyrics.get() && !SystemMedia.lyrics().isEmpty() ? 130 : 98;
        }
        public boolean control(float mx, float my) {
            float dx = (mx - x) / getScale(), dy = (my - y) / getScale();
            var track = SystemMedia.track();
            if (track.status().isEmpty() || dx < 6 || dx > w - 6) return false;
            if (dy >= BAR_Y - 6 && dy <= BAR_Y + 6 && dx >= BAR_LEFT - 4 && dx <= BAR_LEFT + BAR_WIDTH + 4) {
                if (!track.seekable()) {
                    unavailableAt = System.nanoTime();
                    return true;
                }
                seekTrack = track.title();
                seekAt = 0;
                scrubbing = true;
                scrub(mx);
                return true;
            }
            if (dy >= 74 && dy <= 97 && dx >= 65 && dx <= 133) {
                SystemMedia.control(dx < 87 ? "prev" : dx < 111 ? "toggle" : "next");
                return true;
            }
            return false;
        }

        public void clearCover() {
            if (cover != null) cover.close();
            cover = null;
            loadedArt = null;
        }

        public void scrub(float mx) {
            if (scrubbing) seekPosition = Math.clamp(((mx - x) / getScale() - BAR_LEFT) / BAR_WIDTH, 0, 1);
        }

        public boolean finishSeek(float mx) {
            if (!scrubbing) return false;
            scrub(mx);
            scrubbing = false;
            var track = SystemMedia.track();
            if (!track.seekable() || !track.title().equals(seekTrack)) return true;
            long now = System.nanoTime();
            if (SystemMedia.control("seek " + Math.round(seekPosition * 10000))) seekAt = now;
            else unavailableAt = now;
            return true;
        }

        public void cancelSeek() { scrubbing = false; }

        @Override protected void draw(DrawContext ctx, boolean editing) {
            var track = SystemMedia.track();
            if (track.art() != loadedArt) {
                clearCover();
                loadedArt = track.art();
                if (loadedArt != null) try {
                    cover = new com.somevisuals.client.render.GpuImage("Some Visuals music cover", net.minecraft.client.texture.NativeImage.read(loadedArt));
                } catch (java.io.IOException ignored) {}
            }
            HudDraw.glass(ctx, x, y, w, h, 10);
            Render2D.rect(ctx, x + 11, y + 11, 34, 34, 6, Theme.TRACK);
            if (cover == null) text(ctx, "♪", 25, 28, Theme.accent());
            else Render2D.texture(ctx, cover.setup(), x + 11, y + 11, 34, 34, 0, 0, 1, 1, -1);
            String title = Fonts.SEMIBOLD.trim(track.title(), 9, w - 66);
            Fonts.SEMIBOLD.drawCentered(ctx, title, x + 53, y + 20, 9, Theme.TEXT);
            text(ctx, Fonts.SEMIBOLD.trim(track.artist(), 6.3f, w - 66), 53, 31, Theme.TEXT_DIM);
            if (track.status().isEmpty()) return;
            long now = System.nanoTime();
            long failure = Math.max(unavailableAt, SystemMedia.seekRejectedAt());
            String caption = failure != 0 && now - failure < 2_500_000_000L ? "Перемотка недоступна в плеере"
                    : track.subtitle().isBlank() ? track.status() : track.subtitle();
            text(ctx, Fonts.SEMIBOLD.trim(caption, 6.3f, w - 66), 53, 41, Theme.accent());
            long duration = track.durationMs();
            long position = SystemMedia.positionMs(track);
            float progress = duration > 0 ? position / (float) duration : 0;
            if (!track.title().equals(seekTrack)) scrubbing = false;
            if (seekAt != 0 && (!track.title().equals(seekTrack) || SystemMedia.seekRejectedAt() >= seekAt
                    || Math.abs(position - duration * seekPosition) < 600 || now - seekAt > 2_500_000_000L)) seekAt = 0;
            if (scrubbing || seekAt != 0) {
                progress = seekPosition;
                position = Math.round(duration * (double) progress);
            }
            Render2D.rect(ctx, x + BAR_LEFT, y + BAR_Y, BAR_WIDTH, 2, 1, 0x456F819D);
            if (progress > 0) Render2D.gradientH(ctx, x + BAR_LEFT, y + BAR_Y, BAR_WIDTH * progress, 2, 1, Theme.accent(), Theme.accent2());
            if (duration > 0) Render2D.circle(ctx, x + BAR_LEFT + BAR_WIDTH * progress, y + BAR_Y + 1, 2.4f,
                    track.seekable() ? Theme.TEXT : Theme.TEXT_DIM);
            text(ctx, clock(position / 1000), BAR_LEFT, 69, Theme.TEXT_DIM);
            String left = duration > 0 ? "−" + clock((Math.max(0, duration - position) + 999) / 1000) : "Длительность неизвестна";
            float width = Fonts.SEMIBOLD.width(left, 6.3f);
            text(ctx, left, w - BAR_LEFT - width, 69, Theme.TEXT_DIM);
            Render2D.circle(ctx, x + 76, y + 86, 7, 0x356A819D);
            Render2D.circle(ctx, x + 99, y + 86, 10, 0x657E94AE);
            Render2D.circle(ctx, x + 122, y + 86, 7, 0x356A819D);
            mediaArrow(ctx, x + 76, y + 86, -1, true);
            if (track.status().equals("Играет")) {
                Render2D.rect(ctx, x + 96, y + 82, 2, 8, .7f, Theme.TEXT);
                Render2D.rect(ctx, x + 100, y + 82, 2, 8, .7f, Theme.TEXT);
            } else mediaArrow(ctx, x + 99, y + 86, 1, false);
            mediaArrow(ctx, x + 122, y + 86, 1, true);
            if (h > 98) drawLyrics(ctx, position);
        }

        private void drawLyrics(DrawContext ctx, long position) {
            var lines = SystemMedia.lyrics();
            int current = -1;
            for (int i = 0; i < lines.size() && lines.get(i).time() <= position; i++) current = i;
            Render2D.rect(ctx, x + 10, y + 99, w - 20, 25, 5, 0x502C3D53);
            if (current >= 0) {
                var line = lines.get(current);
                float size = 7.2f, available = w - 30;
                String full = line.text();
                var active = new StringBuilder();
                for (var cue : line.cues()) {
                    if (cue.time() > position) break;
                    active.append(cue.text());
                }
                float fullWidth = Fonts.SEMIBOLD.width(full, size);
                float activeWidth = Fonts.SEMIBOLD.width(active.toString(), size);
                float start = x + 15 - Math.clamp(activeWidth - available * .7f, 0, Math.max(0, fullWidth - available));
                ctx.enableScissor((int) (x + 15), (int) (y + 99), (int) (x + w - 15), (int) (y + 114));
                try {
                    Fonts.SEMIBOLD.drawCentered(ctx, full, start, y + 107, size, Theme.TEXT_DIM);
                    Fonts.SEMIBOLD.drawCentered(ctx, active.toString(), start, y + 107, size, Theme.accent());
                } finally { ctx.disableScissor(); }
            }
            if (current + 1 < lines.size()) text(ctx, Fonts.SEMIBOLD.trim(lines.get(current + 1).text(), 6.3f, w - 30),
                    15, 119, Theme.TEXT_DIM);
        }

        private static void mediaArrow(DrawContext ctx, float x, float y, int direction, boolean skip) {
            for (int i = 0; i < 5; i++) {
                float height = 8 - i * 1.5f;
                Render2D.rect(ctx, x + (i - 2) * direction, y - height / 2, 1, height, 0, Theme.TEXT);
            }
            if (skip) Render2D.rect(ctx, x + 4 * direction, y - 3.5f, 1, 7, .4f, Theme.TEXT);
        }

        private static String clock(long seconds) { return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60); }
    }

    public static final class Death extends Panel {
        private static final String[] DIRECTIONS = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};
        private Vec3d point;
        private RegistryKey<World> dimension;
        private ClientPlayNetworkHandler connection;
        private boolean dead;
        private boolean prompted;
        private boolean asking, clearHeld, keepHeld;
        private String label;
        public Death() { super("death",ModuleManager.HUD.death,.5f,.1f); }
        public void tick(MinecraftClient client) {
            boolean clear = InputUtil.isKeyPressed(client.getWindow(), GLFW.GLFW_KEY_F8);
            boolean keep = InputUtil.isKeyPressed(client.getWindow(), GLFW.GLFW_KEY_F9);
            boolean clearPressed = clear && !clearHeld, keepPressed = keep && !keepHeld;
            clearHeld = clear;
            keepHeld = keep;
            if (connection != client.getNetworkHandler()) {
                connection = client.getNetworkHandler(); point = null; dead = false; prompted = false;
            }
            asking = false;
            if (client.player == null || client.world == null) return;
            boolean screen = client.currentScreen instanceof DeathScreen || !client.player.isAlive();
            if (screen && !dead) {
                point = client.player.getEntityPos();
                dimension = client.world.getRegistryKey();
                prompted = false;
            }
            dead = screen;
            if (dead || point == null || !isVisible() || !ModuleManager.HUD.isEnabled()
                    || !dimension.equals(client.world.getRegistryKey())) return;
            double distance = point.squaredDistanceTo(client.player.getEntityPos());
            if (distance > 36) prompted = false;
            asking = distance <= 25 && !prompted;
            if (asking && client.currentScreen == null && !client.options.hudHidden && (clearPressed || keepPressed)) {
                answer(clearPressed);
            }
        }

        private void answer(boolean clear) {
            prompted = true;
            asking = false;
            if (clear) point = null;
        }

        public boolean clickPrompt(float mx, float my) {
            if (!asking || label == null || !isVisible() || !ModuleManager.HUD.isEnabled()) return false;
            float localX = (mx - x) / getScale(), localY = (my - y) / getScale();
            if (localY < 29 || localY > 41) return false;
            if (localX >= 5 && localX <= 61) answer(true);
            else if (localX >= 65 && localX <= 121) answer(false);
            else return false;
            return true;
        }
        @Override protected void layout(boolean editing) {
            var c = MinecraftClient.getInstance();
            label = null;
            if (point != null && c.world != null && c.player != null && c.player.isAlive() && dimension.equals(c.world.getRegistryKey())) {
                Vec3d d = point.subtract(c.player.getEntityPos());
                double yaw = Math.toDegrees(Math.atan2(-d.x,d.z)) - c.player.getYaw();
                String direction = d.horizontalLength() < 1 ? "•" : DIRECTIONS[Math.floorMod((int) Math.round(yaw / 45), 8)];
                label = direction + "  " + Math.round(d.length()) + " м   ·   " + (int)Math.floor(point.x) + ", " + (int)Math.floor(point.y) + ", " + (int)Math.floor(point.z);
            } else if (editing) label = title;
            w = label == null ? 80 : Fonts.SEMIBOLD.width(label,6.3f) + 22; h = 17;
            if (asking && label != null) {
                w = Math.max(w, 126);
                h = 46;
            }
        }
        @Override protected boolean hasContent(boolean editing) { return label != null; }
        @Override protected void draw(DrawContext ctx, boolean editing) {
            if (label == null) return;
            HudDraw.glass(ctx,x,y,w,h,5);
            text(ctx,"×",5,8.5f,0xFFFF7988);
            text(ctx,label,14,8.5f,Theme.TEXT);
            if (asking) {
                text(ctx, "Сбросить метку?", 6, 23, Theme.TEXT_DIM);
                Render2D.rect(ctx, x + 5, y + 29, 56, 12, 3, Theme.accent(.35f));
                Render2D.rect(ctx, x + 65, y + 29, 56, 12, 3, Theme.TRACK);
                text(ctx, "F8 Сбросить", 9, 35, Theme.TEXT);
                text(ctx, "F9 Оставить", 69, 35, Theme.TEXT);
            }
        }
    }
}
