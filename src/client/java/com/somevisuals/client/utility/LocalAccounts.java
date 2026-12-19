package com.somevisuals.client.utility;

import com.mojang.authlib.GameProfile;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.session.Session;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public final class LocalAccounts {
    private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("somevisuals/local-accounts.txt");
    private static volatile Session selected;

    private LocalAccounts() {}

    public static boolean valid(String name) { return name.matches("[A-Za-z0-9_]{3,16}"); }

    public static List<String> names() throws IOException {
        return Files.exists(FILE) ? Files.readAllLines(FILE).stream().filter(LocalAccounts::valid).distinct().sorted().toList() : List.of();
    }

    public static void select(String name) throws IOException {
        if (!valid(name)) throw new IllegalArgumentException("Ник: 3–16 латинских букв, цифр или подчёркиваний");
        var names = new java.util.ArrayList<>(names());
        if (!names.contains(name)) {
            names.add(name);
            Files.createDirectories(FILE.getParent());
            Files.write(FILE, names);
        }
        UUID id = UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
        selected = new Session(name, id, "", Optional.empty(), Optional.empty());
    }

    public static Session selected() { return selected; }
    public static void restore() { selected = null; }

    public static GameProfile profile(Session session) {
        return new GameProfile(session.getUuidOrNull(), session.getUsername());
    }
}
