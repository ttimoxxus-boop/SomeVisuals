package com.somevisuals.client.utility;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

public final class FriendManager {
    private static final Set<String> FRIENDS = new HashSet<>();
    private FriendManager() {}

    public static boolean isFriend(String name) { return FRIENDS.contains(name.toLowerCase(Locale.ROOT)); }
    public static boolean hasFriends() { return !FRIENDS.isEmpty(); }
    public static String names() { return String.join(", ", FRIENDS); }
    public static void add(String name) { if (name != null && !name.isBlank()) FRIENDS.add(name.toLowerCase(Locale.ROOT)); }
    public static void remove(String name) { if (name != null) FRIENDS.remove(name.toLowerCase(Locale.ROOT)); }
    public static JsonArray save() { var out = new JsonArray(); FRIENDS.forEach(out::add); return out; }
    public static void load(JsonElement json) {
        FRIENDS.clear();
        if (!(json instanceof JsonArray array)) return;
        for (var value : array) if (value.isJsonPrimitive()) add(value.getAsString());
    }
}
