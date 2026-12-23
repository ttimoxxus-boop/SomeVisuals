package com.somevisuals.client;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.somevisuals.client.gui.Theme;
import com.somevisuals.client.hud.HudManager;
import com.somevisuals.client.hud.HudWidget;
import com.somevisuals.client.module.Module;
import com.somevisuals.client.module.ModuleManager;
import com.somevisuals.client.module.setting.BindSetting;
import com.somevisuals.client.module.setting.ColorSetting;
import com.somevisuals.client.module.setting.BooleanSetting;
import com.somevisuals.client.module.setting.ModeSetting;
import com.somevisuals.client.module.setting.NumberSetting;
import com.somevisuals.client.module.setting.Setting;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.StandardCopyOption;
import java.util.List;

public final class Config {

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("somevisuals.json");
    private static long saveAt;
    private static boolean loading;
    private static String activeProfile = "";

    public static void changed() {
        if (!loading) saveAt = System.nanoTime() + 300_000_000L;
    }

    public static void flushPending() {
        if (saveAt != 0 && System.nanoTime() >= saveAt) save();
    }

    private Config() {
    }

    public static String activeProfile() {
        return activeProfile;
    }

    public static void setActiveProfile(String name) {
        activeProfile = name == null ? "" : name;
    }

    public static void save() {
        saveAt = 0;
        try {
            JsonObject root = buildRoot();
            JsonObject main = root.deepCopy();
            if (!activeProfile.isEmpty()) main.addProperty("config", activeProfile);
            writeJson(FILE, main);
            if (!activeProfile.isEmpty() && ConfigProfiles.valid(activeProfile)) {
                try {
                    ConfigProfiles.writeRoot(activeProfile, root);
                } catch (Exception e) {
                    SomeVisualsClient.LOGGER.error("Failed to save active config profile", e);
                }
            }
        } catch (Exception e) {
            SomeVisualsClient.LOGGER.error("Failed to save config", e);
        }
    }

    static void write(Path file) throws java.io.IOException {
        writeJson(file, buildRoot());
    }

    static void writeRoot(Path file, JsonObject root) throws java.io.IOException {
        writeJson(file, root);
    }

    private static JsonObject buildRoot() {
        JsonObject root = new JsonObject();
        root.addProperty("theme", Theme.current().name());
        root.add("themeColors", writeSettings(ModuleManager.COLORS.getSettings()));

        JsonObject modules = new JsonObject();
        for (Module module : ModuleManager.all()) {
            JsonObject m = new JsonObject();
            m.addProperty("enabled", module.isEnabledRaw());
            m.addProperty("key", module.getKey());
            m.add("settings", writeSettings(module.getSettings()));
            modules.add(module.getName(), m);
        }
        root.add("modules", modules);

        JsonObject hud = new JsonObject();
        for (HudWidget widget : HudManager.widgets()) {
            JsonObject w = new JsonObject();
            w.addProperty("x", widget.getFx());
            w.addProperty("y", widget.getFy());
            w.addProperty("scale", widget.getScale());
            w.add("options", writeSettings(widget.options()));
            hud.add(widget.id, w);
        }
        root.add("hud", hud);
        root.add("friends", com.somevisuals.client.utility.FriendManager.save());
        return root;
    }

    private static void writeJson(Path file, JsonObject root) throws java.io.IOException {
        Files.createDirectories(file.getParent());
        Path pending = Files.createTempFile(file.getParent(), "somevisuals-", ".tmp");
        try {
            Files.writeString(pending, GSON.toJson(root));
            try {
                Files.move(pending, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(pending, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(pending);
        }
    }

    public static void load() {
        if (!Files.exists(FILE)) return;
        try {
            read(FILE);
        } catch (Exception e) {
            SomeVisualsClient.LOGGER.error("Failed to load config", e);
        }
    }

    static void read(Path file) throws java.io.IOException {
        JsonObject root = GSON.fromJson(Files.readString(file), JsonObject.class);
        if (root == null || !(root.get("modules") instanceof JsonObject) || !(root.get("hud") instanceof JsonObject)) {
            if (!file.equals(FILE)) throw new java.io.IOException("Некорректный профиль");
            if (root == null) return;
        }
        loading = true;
        try {
            if (file.equals(FILE)) {
                String saved = "";
                if (root.get("config") instanceof JsonPrimitive primitive && primitive.isString()) {
                    String name = primitive.getAsString();
                    if (ConfigProfiles.valid(name) && ConfigProfiles.exists(name)) saved = name;
                }
                activeProfile = saved;
            }
            if (root.has("theme")) {
                try {
                    Theme.setInstant(Theme.Accent.valueOf(root.get("theme").getAsString()));
                } catch (RuntimeException ignored) {
                }
            }
            readSettings(ModuleManager.COLORS.getSettings(), object(root, "themeColors"));
            com.somevisuals.client.utility.FriendManager.load(root.get("friends"));
            JsonObject modules = object(root, "modules");
            if (modules != null) {
                if (!modules.has(ModuleManager.TARGET_HUD.getName()) && modules.get("HUD") instanceof JsonObject oldHud
                        && oldHud.get("settings") instanceof JsonObject oldSettings) {
                    JsonElement prior = oldSettings.get("Target HUD");
                    if (prior == null) prior = oldSettings.get("Target HUD • одиночная игра");
                    if (prior != null && prior.isJsonPrimitive() && prior.getAsJsonPrimitive().isBoolean()) {
                        ModuleManager.TARGET_HUD.restoreEnabled(prior.getAsBoolean());
                    }
                }
                for (Module module : ModuleManager.all()) {
                    JsonObject m = object(modules, module.getName());
                    if (m == null && module == ModuleManager.CROSSHAIR) m = object(modules, "Crosshair Editor");
                    if (m == null && module == ModuleManager.HAND_ANIMATIONS) {
                        m = object(modules, "Swing Animation");
                        if (m == null) m = object(modules, "Hand Animations");
                    }
                    if (m == null && module == ModuleManager.TOTEM_TRACKER) m = object(modules, "Totem Tracker");
                    if (m == null) {
                        String previousName = switch (module.getName()) {
                            case "Motion Blur" -> "MotionBlur";
                            case "World Customizer" -> "Custom World";
                            case "Prediction" -> "Projectile Preview";
                            case "Low HP" -> "Low Health Vignette";
                            case "Totem Bar" -> "Totem Indicator";
                            case "Custom Sounds" -> "HitSound";
                            default -> null;
                        };
                        if (previousName != null) m = object(modules, previousName);
                    }
                    if (m == null) continue;
                    if (m.get("enabled") instanceof com.google.gson.JsonPrimitive enabled && enabled.isBoolean()) module.restoreEnabled(enabled.getAsBoolean());
                    if (m.has("key")) {
                        try {
                            int key = m.get("key").getAsInt();
                            if (key == -1 || key >= 32 && key <= org.lwjgl.glfw.GLFW.GLFW_KEY_LAST) module.setKey(key);
                        } catch (RuntimeException ignored) {}
                    }
                    readSettings(module.getSettings(), object(m, "settings"));
                }
            }
            JsonObject hud = object(root, "hud");
            if (hud != null) {
                for (HudWidget widget : HudManager.widgets()) {
                    JsonObject w = object(hud, widget.id);
                    if (w == null) continue;
                    try {
                        if (w.has("x") && w.has("y")) widget.setPosition(w.get("x").getAsFloat(), w.get("y").getAsFloat());
                        if (w.has("scale")) widget.setScale(w.get("scale").getAsFloat());
                    } catch (RuntimeException ignored) {}
                    readSettings(widget.options(), object(w, "options"));
                }
            }
        } finally {
            loading = false;
        }
    }

    private static JsonObject object(JsonObject parent, String key) {
        return parent.get(key) instanceof JsonObject object ? object : null;
    }

    private static JsonObject writeSettings(List<? extends Setting<?>> settings) {
        JsonObject out = new JsonObject();
        for (Setting<?> setting : settings) {
            if (setting instanceof com.somevisuals.client.module.setting.ActionSetting) continue;
            Object value = setting.get();
            if (value instanceof Boolean b) out.addProperty(setting.getName(), b);
            else if (value instanceof Number n) out.addProperty(setting.getName(), n);
            else if (value != null) out.addProperty(setting.getName(), value.toString());
        }
        return out;
    }

    private static void readSettings(List<? extends Setting<?>> settings, JsonObject in) {
        if (in == null) return;
        for (Setting<?> setting : settings) {
            JsonElement e = in.get(setting.getName());
            if (e == null && setting == ModuleManager.HAND_ANIMATIONS.noEquipReset && in.has("Покачивание при смене предмета")) {
                try {
                    ModuleManager.HAND_ANIMATIONS.noEquipReset.set(!in.get("Покачивание при смене предмета").getAsBoolean());
                } catch (IllegalStateException | UnsupportedOperationException ignored) {}
                continue;
            }
            if (e == null) {
                if (setting == ModuleManager.HUD.inventory) e = in.get("InventoryPreview");
                if (setting == ModuleManager.HUD.watermark) e = in.get("Ватермарка");
                if (setting == ModuleManager.HUD.armorHud) e = in.get("Броня");
                if (setting == ModuleManager.HAND_ANIMATIONS.mode) e = in.get("Стиль");
                if (setting == ModuleManager.HUD.cooldowns) e = in.get("CooldownsWidget");
                if (setting == ModuleManager.ATMOSPHERE.sun) {
                    e = in.get("Кастомные солнце и луна");
                    if (e == null) e = in.get("Скрыть солнце");
                }
                if (setting == ModuleManager.PARTICLES.ambient) e = in.get("Вокруг игрока");
            }
            if (e == null && setting == ModuleManager.ATMOSPHERE.fog && in.has("Убрать туман")) {
                try {
                    ModuleManager.ATMOSPHERE.fog.set(in.get("Убрать туман").getAsBoolean()
                            ? com.somevisuals.client.module.visual.Visuals.Atmosphere.NO_FOG
                            : com.somevisuals.client.module.visual.Visuals.Atmosphere.VANILLA_FOG);
                } catch (IllegalStateException | UnsupportedOperationException ignored) {}
                continue;
            }
            if (e == null) continue;
            try {
                switch (setting) {
                    case BooleanSetting b -> b.set(e.getAsBoolean());
                    case NumberSetting n -> n.set(e.getAsFloat());
                    case ModeSetting m -> {
                          String value = e.getAsString();
                          if (m == ModuleManager.TRAILS.trailStyle && value.equals("Призма")) value = "Лента";
                          if (m == ModuleManager.ATMOSPHERE.fog && value.equals("Кастомный")) {
                              value = com.somevisuals.client.module.visual.Visuals.Atmosphere.VANILLA_FOG;
                          }
                         if (m == ModuleManager.HAND_ANIMATIONS.mode) value = switch (value) {
                              case "Spin", "SideSpin", "Twirl" -> "Spin";
                              default -> "Bonk";
                         };
                          if (m == ModuleManager.PARTICLES.shape) value =
                                  com.somevisuals.client.module.visual.Visuals.Particles.Shape.migrateLabel(value);
                        if (m == ModuleManager.TARGET_ESP.mode) value = switch (value) {
                            case "Box" -> "Cube";
                            case "Orbit", "Pulsing" -> "Ghost";
                            case "Helix", "Crown" -> "Crystals";
                            default -> value;
                        };
                        if (m == ModuleManager.ITEM_SWAP_MODE) value = switch (value) {
                            case "Голова ↔ Тотем" -> "Сфера ↔ Талик";
                            case "Два тотема" -> "Два талика";
                            case "Две головы" -> "Две сферы";
                            default -> value;
                        };
                        if (m == ModuleManager.KILL_EFFECT.style) value = switch (value) {
                            case "Молния", "Небесный луч" -> "Lightning";
                            case "Мороз", "Ледяная статуя" -> "Frost";
                            case "Вознесение", "Растворение" -> "Soul";
                            case "Взрыв", "Звездопад" -> "Vortex";
                            case "Раскол", "Магма" -> "Shatter";
                            default -> value;
                        };
                        if (m == ModuleManager.HIT_SOUND.sound || m == ModuleManager.TOTEM_SOUND.sound
                                || m == ModuleManager.KILL_SOUND.sound || m.getModes().contains(value)) m.set(value);
                    }
                    case BindSetting k -> k.set(e.getAsInt());
                    case ColorSetting color -> color.set(e.getAsInt());
                    default -> {
                    }
                }
            } catch (Exception ignored) {
            }
        }
    }
}
