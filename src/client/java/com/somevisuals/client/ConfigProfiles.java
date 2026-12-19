package com.somevisuals.client;

import com.google.gson.JsonObject;
import net.fabricmc.loader.api.FabricLoader;

import java.awt.Desktop;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;

public final class ConfigProfiles {
    private static final Path FOLDER = FabricLoader.getInstance().getConfigDir().resolve("somevisuals/configs");
    private static final Pattern NAME = Pattern.compile("[\\p{L}\\p{N}_-][\\p{L}\\p{N}_ -]{0,39}");
    private ConfigProfiles() {}

    public static boolean valid(String name) {
        return name != null && NAME.matcher(name).matches();
    }

    private static Path file(String name) throws IOException {
        if (!valid(name)) throw new IOException("Имя: до 40 букв, цифр, пробелов, дефисов или подчёркиваний");
        return FOLDER.resolve(name + ".json");
    }

    public static List<String> list() throws IOException {
        Files.createDirectories(FOLDER);
        try (var files = Files.list(FOLDER)) {
            return files.filter(p -> Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS))
                    .map(p -> p.getFileName().toString()).filter(n -> n.endsWith(".json"))
                    .map(n -> n.substring(0, n.length() - 5)).filter(ConfigProfiles::valid)
                    .sorted(String.CASE_INSENSITIVE_ORDER).toList();
        }
    }

    public static boolean exists(String name) throws IOException { return Files.exists(file(name), LinkOption.NOFOLLOW_LINKS); }

    public static String active() {
        return Config.activeProfile();
    }

    public static void save(String name) throws IOException {
        Config.write(file(name));
    }

    static void writeRoot(String name, JsonObject root) throws IOException {
        Config.writeRoot(file(name), root);
    }

    public static void saveAndActivate(String name) throws IOException {
        file(name);
        Config.setActiveProfile(name);
        Config.save();
    }

    public static void load(String name) throws IOException {
        Path path = file(name);
        if (!Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Конфиг не найден");
        Config.read(path);
        Config.setActiveProfile(name);
        Config.save();
    }

    public static void delete(String name) throws IOException {
        Path path = file(name);
        if (!Files.exists(path, LinkOption.NOFOLLOW_LINKS)) throw new IOException("Конфиг не найден");
        Files.delete(path);
        if (name.equals(Config.activeProfile())) {
            Config.setActiveProfile("");
            Config.save();
        }
    }

    public static String displayFolder() {
        try {
            Path rel = FabricLoader.getInstance().getGameDir().relativize(FOLDER);
            if (!rel.isAbsolute() && !rel.startsWith("..")) return rel.toString().replace('\\', '/');
        } catch (IllegalArgumentException ignored) {
        }
        return FOLDER.toString();
    }

    public static void openFolder() throws IOException {
        Files.createDirectories(FOLDER);
        Path folder = FOLDER.toAbsolutePath();
        if (System.getProperty("os.name", "").toLowerCase().contains("win")) {
            try {
                new ProcessBuilder("explorer.exe", folder.toString()).start();
                return;
            } catch (IOException ignored) {
            }
        }
        if (!Desktop.isDesktopSupported() || !Desktop.getDesktop().isSupported(Desktop.Action.OPEN)) {
            throw new IOException("Открытие папки недоступно: " + folder);
        }
        Desktop.getDesktop().open(folder.toFile());
    }
}
