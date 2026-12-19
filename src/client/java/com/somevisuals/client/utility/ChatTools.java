package com.somevisuals.client.utility;

import com.somevisuals.client.module.ModuleManager;
import net.fabricmc.fabric.api.client.message.v1.ClientSendMessageEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayNetworkHandler;
import net.minecraft.text.Text;

import java.util.Locale;

public final class ChatTools {
    private static final String CYRILLIC = "йцукенгшщзхъфывапролджэячсмитьбю";
    private static final String LATIN = "qwertyuiop[]asdfghjkl;'zxcvbnm,.";
    private static String pending;
    private static long pendingAt;
    private static ClientPlayNetworkHandler pendingConnection;

    private ChatTools() {}

    public static void register() {
        ClientSendMessageEvents.ALLOW_COMMAND.register(ChatTools::confirm);
    }

    public static String correctLayout(String message) {
        if (!ModuleManager.CHAT_HELPER.isEnabled() || message.length() < 2) return message;
        char prefix = message.charAt(0);
        if (prefix != '/' && prefix != '.') return message;
        int end = message.indexOf(' ');
        if (end < 0) end = message.length();
        StringBuilder command = new StringBuilder("/");
        boolean corrected = false;
        for (int i = 1; i < end; i++) {
            char original = message.charAt(i);
            int index = CYRILLIC.indexOf(Character.toLowerCase(original));
            if (index < 0) command.append(original);
            else {
                command.append(LATIN.charAt(index));
                corrected = true;
            }
        }
        return corrected ? command.append(message, end, message.length()).toString() : message;
    }

    private static boolean confirm(String command) {
        var client = MinecraftClient.getInstance();
        String[] parts = command.stripLeading().split("\\s+");
        if (parts.length >= 1 && parts[0].equalsIgnoreCase("friend")) {
            if (parts.length == 1) {
                if (client.player != null) client.player.sendMessage(Text.literal("/friend add <ник> | /friend del <ник> | /friend list"), false);
                return false;
            }
            if (parts[1].equalsIgnoreCase("add") && parts.length >= 3) {
                FriendManager.add(parts[2]);
                com.somevisuals.client.Config.changed();
                if (client.player != null) client.player.sendMessage(Text.literal("Друг добавлен: " + parts[2]), false);
            } else if (parts[1].equalsIgnoreCase("del") && parts.length >= 3) {
                FriendManager.remove(parts[2]);
                com.somevisuals.client.Config.changed();
                if (client.player != null) client.player.sendMessage(Text.literal("Друг удалён: " + parts[2]), false);
            } else if (parts[1].equalsIgnoreCase("list") && client.player != null) {
                client.player.sendMessage(Text.literal("Друзья: " + FriendManager.names()), false);
            }
            return false;
        }
        var connection = client.getNetworkHandler();
        String root = command.stripLeading().split("\\s+", 2)[0].toLowerCase(Locale.ROOT);
        root = root.substring(root.lastIndexOf(':') + 1);
        boolean guarded = switch (root) {
            case "clear" -> ModuleManager.GUARD_CLEAR.get();
            case "suicide" -> ModuleManager.GUARD_SUICIDE.get();
            default -> false;
        };
        if (!ModuleManager.COMMAND_SAFE.isEnabled() || client.player == null || !guarded) {
            pending = null;
            pendingConnection = null;
            return true;
        }
        long now = System.nanoTime();
        if (connection == pendingConnection && command.equals(pending) && now - pendingAt < 5_000_000_000L) {
            pending = null;
            pendingConnection = null;
            return true;
        }
        pending = command;
        pendingAt = now;
        pendingConnection = connection;
        client.player.sendMessage(Text.literal("Повтори команду в течение 5 секунд для подтверждения."), false);
        return false;
    }
}
