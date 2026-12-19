package com.somevisuals.client.utility;

import com.somevisuals.client.module.ModuleManager;
import net.minecraft.client.MinecraftClient;

import java.util.regex.Pattern;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.text.Text;

public final class StreamerPrivacy {
    private static List<String> cachedNames = List.of();
    private static Pattern chatNames;
    private static final String ALIAS = "не скажу)";
    private static final Pattern ANARCHY = Pattern.compile("(?iu)(?:анархи[яиюе]|anarchy)\\s*(?:[№#:\\-]?\\s*\\d+[\\w-]*)?");
    private StreamerPrivacy() {}

    public static String name(String name) {
        if (!ModuleManager.STREAMER.isEnabled()) return name;
        return ALIAS;
    }

    public static String chat(String message) {
        var client = MinecraftClient.getInstance();
        String self = client.getSession().getUsername();
        List<String> names = new ArrayList<>();
        if (!self.isBlank()) names.add(self);
        var network = client.getNetworkHandler();
        if (network != null) {
            for (var entry : network.getPlayerList()) {
                String name = entry.getProfile().name();
                if (!name.isBlank() && !name.equalsIgnoreCase(self)) names.add(name);
            }
        }
        if (!names.equals(cachedNames)) {
            cachedNames = names;
            String alternatives = String.join("|", names.stream().map(Pattern::quote).toList());
            chatNames = names.isEmpty() ? null : Pattern.compile("(?i)(?<![a-z0-9_])(?:" + alternatives + ")(?![a-z0-9_])");
        }
        return chatNames == null ? message : chatNames.matcher(message)
                .replaceAll(match -> match.group().equalsIgnoreCase(self) ? "Вы" : "Игрок");
    }

    public static Text text(Text text) {
        if (!ModuleManager.STREAMER.isEnabled() || text == null) return text;
        String original = text.getString();
        String masked = ANARCHY.matcher(original).replaceAll(ALIAS);
        String self = MinecraftClient.getInstance().getSession().getUsername();
        if (!self.isBlank()) masked = masked.replaceAll("(?i)(?<![a-z0-9_])" + Pattern.quote(self) + "(?![a-z0-9_])", ALIAS);
        return original.equals(masked) ? text : Text.literal(masked).setStyle(text.getStyle());
    }
}
