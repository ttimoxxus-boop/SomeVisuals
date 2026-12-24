package com.somevisuals.client.utility;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.somevisuals.client.SomeVisualsClient;
import net.minecraft.SharedConstants;
import net.minecraft.client.MinecraftClient;

import java.io.File;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

public final class DiscordPresence {
    public static final String APPLICATION_ID = "1585594037346373635";
    private static final String DISCORD_URL = "https://discord.gg/UUtH9xaU76";
    private static final int OP_HANDSHAKE = 0, OP_FRAME = 1, OP_CLOSE = 2, OP_PING = 3, OP_PONG = 4;
    private static final long REFRESH_MS = 15_000L;

    private static volatile boolean running;
    private static Thread worker;

    private DiscordPresence() {}

    public static void start() {
        if (running || APPLICATION_ID.isBlank()) return;
        running = true;
        worker = new Thread(DiscordPresence::loop, "SomeVisuals Discord RPC");
        worker.setDaemon(true);
        worker.start();
    }

    public static void stop() {
        running = false;
        Thread thread = worker;
        worker = null;
        if (thread != null) thread.interrupt();
    }

    private static void loop() {
        String lastError = null;
        boolean logged = false;
        while (running) {
            try (Connection connection = Connection.open()) {
                if (!logged) {
                    SomeVisualsClient.LOGGER.info("Discord Rich Presence connected");
                    logged = true;
                }
                lastError = null;
                long since = System.currentTimeMillis();
                long lastSent = 0;
                String lastState = null;
                while (running) {
                    State state = snapshot();
                    long now = System.currentTimeMillis();
                    boolean changed = !state.id.equals(lastState);
                    if (changed) {
                        since = now;
                        lastState = state.id;
                    }
                    if (changed || now - lastSent >= REFRESH_MS) {
                        connection.setActivity(activity(state, since));
                        lastSent = now;
                    }
                    Thread.sleep(1_000L);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception e) {
                String message = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
                if (running && !message.equals(lastError)) {
                    SomeVisualsClient.LOGGER.warn("Discord Rich Presence: {}", message);
                    lastError = message;
                }
                try {
                    Thread.sleep(10_000L);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
    }

    private static State snapshot() {
        MinecraftClient client = MinecraftClient.getInstance();
        String language = "en_us";
        boolean inWorld = false, singleplayer = false;
        if (client != null) {
            try {
                if (client.getLanguageManager() != null) language = client.getLanguageManager().getLanguage();
            } catch (Exception ignored) {
            }
            inWorld = client.world != null && client.player != null;
            if (inWorld) {
                try {
                    singleplayer = client.isInSingleplayer();
                } catch (Exception ignored) {
                }
            }
        }
        boolean russian = language != null && language.toLowerCase(Locale.ROOT).startsWith("ru");
        if (!inWorld) return new State("menu", russian ? "В главном меню" : "Main menu", russian);
        if (singleplayer) return new State("singleplayer", russian ? "В одиночной игре" : "Singleplayer", russian);
        return new State("multiplayer", russian ? "В сетевой игре" : "Multiplayer", russian);
    }

    private static JsonObject activity(State state, long since) {
        String version = gameVersion();
        JsonObject activity = new JsonObject();
        activity.addProperty("details", "Some Visuals " + version);
        activity.addProperty("state", state.label);
        JsonObject timestamps = new JsonObject();
        timestamps.addProperty("start", since);
        activity.add("timestamps", timestamps);
        JsonObject assets = new JsonObject();
        assets.addProperty("large_image", "logo");
        assets.addProperty("large_text", "Some Visuals " + version);
        activity.add("assets", assets);
        JsonArray buttons = new JsonArray();
        JsonObject button = new JsonObject();
        button.addProperty("label", state.russian ? "Наш Discord" : "Our Discord");
        button.addProperty("url", DISCORD_URL);
        buttons.add(button);
        activity.add("buttons", buttons);
        activity.addProperty("instance", false);
        return activity;
    }

    private static String gameVersion() {
        try {
            return SharedConstants.getGameVersion().name();
        } catch (Throwable ignored) {
            return "1.21.11";
        }
    }

    private record State(String id, String label, boolean russian) {}

    private static final class Connection implements AutoCloseable {
        private final RandomAccessFile pipe;
        private int nonce;

        private Connection(RandomAccessFile pipe) {
            this.pipe = pipe;
        }

        static Connection open() throws Exception {
            for (int i = 0; i < 10; i++) {
                File file = new File("\\\\.\\pipe\\discord-ipc-" + i);
                if (!file.exists()) continue;
                RandomAccessFile pipe;
                try {
                    pipe = new RandomAccessFile(file, "rw");
                } catch (Exception ignored) {
                    continue;
                }
                Connection connection = new Connection(pipe);
                try {
                    JsonObject handshake = new JsonObject();
                    handshake.addProperty("v", 1);
                    handshake.addProperty("client_id", APPLICATION_ID);
                    connection.write(OP_HANDSHAKE, handshake.toString());
                    String response = connection.read();
                    var root = JsonParser.parseString(response).getAsJsonObject();
                    if (!root.has("evt") || !"READY".equals(root.get("evt").getAsString())) {
                        throw new IllegalStateException("Discord rejected handshake: " + response);
                    }
                    return connection;
                } catch (Exception e) {
                    connection.close();
                    throw e;
                }
            }
            throw new IllegalStateException("Discord is not running");
        }

        void setActivity(JsonObject activity) throws Exception {
            JsonObject args = new JsonObject();
            args.addProperty("pid", ProcessHandle.current().pid());
            if (activity != null) args.add("activity", activity);
            JsonObject payload = new JsonObject();
            payload.addProperty("cmd", "SET_ACTIVITY");
            payload.add("args", args);
            payload.addProperty("nonce", "somevisuals-" + (++nonce));
            write(OP_FRAME, payload.toString());
            String response = read();
            if (response.contains("\"evt\":\"ERROR\"") || response.contains("\"evt\": \"ERROR\"")) {
                SomeVisualsClient.LOGGER.warn("Discord Rich Presence error: {}", response);
            }
        }

        private void write(int opcode, String json) throws Exception {
            byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
            ByteBuffer buffer = ByteBuffer.allocate(8 + bytes.length).order(ByteOrder.LITTLE_ENDIAN);
            buffer.putInt(opcode).putInt(bytes.length).put(bytes);
            pipe.write(buffer.array());
        }

        private String read() throws Exception {
            while (true) {
                byte[] header = new byte[8];
                pipe.readFully(header);
                ByteBuffer hb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
                int opcode = hb.getInt();
                int length = hb.getInt();
                if (length < 0 || length > 4 * 1024 * 1024) {
                    throw new IllegalStateException("Invalid Discord frame length " + length);
                }
                byte[] payload = new byte[length];
                pipe.readFully(payload);
                String text = new String(payload, StandardCharsets.UTF_8);
                if (opcode == OP_PING) {
                    write(OP_PONG, text);
                    continue;
                }
                if (opcode == OP_CLOSE) throw new IllegalStateException("Discord closed the connection: " + text);
                if (opcode == OP_FRAME) return text;
            }
        }

        @Override
        public void close() {
            try {
                pipe.close();
            } catch (Exception ignored) {
            }
        }
    }
}
