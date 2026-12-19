package com.somevisuals.client.utility;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;

public final class SystemMedia {
    public record Track(String title, String artist, String status, long positionMs, long durationMs,
                        String subtitle, byte[] art, boolean seekable, double rate, long sampledAt) {}
    private static final Track EMPTY = new Track("Нет активного трека", "", "", 0, 0, "", null, false, 0, 0);
    private static final boolean WINDOWS = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");
    private static volatile Track current = EMPTY;
    private static volatile java.util.List<MediaLyrics.Line> lyrics = java.util.List.of();
    private static volatile long seekRejectedAt;
    private static Thread reader;
    private static Process process;
    private static long retryAt;

    private SystemMedia() {}
    public static Track track() { return current; }
    public static java.util.List<MediaLyrics.Line> lyrics() { return lyrics; }

    public static long positionMs(Track track) {
        double elapsed = Math.clamp((System.nanoTime() - track.sampledAt) / 1e6, 0, 800);
        long position = track.positionMs + Math.round(elapsed * track.rate);
        return track.durationMs > 0 ? Math.min(position, track.durationMs) : position;
    }

    public static long seekRejectedAt() { return seekRejectedAt; }

    public static synchronized void update(boolean enabled) {
        if (!enabled) { close(); return; }
        if (!WINDOWS || reader != null || System.nanoTime() < retryAt) return;
        reader = new Thread(SystemMedia::read, "Some Visuals media");
        reader.setDaemon(true);
        reader.start();
    }

    private static void read() {
        Thread self = Thread.currentThread();
        try (var script = SystemMedia.class.getResourceAsStream("/assets/somevisuals/media-smtc.ps1")) {
            if (script == null) return;
            String code = new String(script.readAllBytes(), StandardCharsets.UTF_8);
            String encoded = Base64.getEncoder().encodeToString(code.getBytes(StandardCharsets.UTF_16LE));
            synchronized (SystemMedia.class) {
                if (reader != self) return;
                process = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive", "-EncodedCommand", encoded)
                        .redirectError(ProcessBuilder.Redirect.DISCARD).start();
            }
            Process running;
            synchronized (SystemMedia.class) { running = reader == self ? process : null; }
            if (running == null) return;
            try (var lines = new BufferedReader(new InputStreamReader(running.getInputStream(), StandardCharsets.UTF_8))) {
                for (String line; (line = lines.readLine()) != null;) {
                    Track previous = current;
                    Track next = line.startsWith("@") ? previous : parse(line);
                    boolean changed = !previous.title.equals(next.title) || !previous.artist.equals(next.artist);
                    var nextLyrics = changed && next != EMPTY ? MediaLyrics.load(next.title, next.artist) : java.util.List.<MediaLyrics.Line>of();
                    synchronized (SystemMedia.class) {
                        if (reader != self) return;
                        if (line.equals("@seek|0")) seekRejectedAt = System.nanoTime();
                        else if (!line.startsWith("@")) {
                            if (changed) lyrics = nextLyrics;
                            current = next;
                        }
                    }
                }
            }
        } catch (Exception ignored) {
            // Media integration is optional; the widget keeps its empty state.
        } finally {
            synchronized (SystemMedia.class) {
                if (reader == self) {
                    close();
                    retryAt = System.nanoTime() + 10_000_000_000L;
                }
            }
        }
    }

    private static Track parse(String line) {
        if (line.equals("-")) return EMPTY;
        String[] parts = line.split("\\|", -1);
        if (parts.length != 9) return EMPTY;
        try {
            var base64 = Base64.getDecoder();
            String title = new String(base64.decode(parts[0]), StandardCharsets.UTF_8);
            String artist = new String(base64.decode(parts[1]), StandardCharsets.UTF_8);
            long duration = Math.max(0, Long.parseLong(parts[4]));
            long position = Math.max(0, Long.parseLong(parts[3]));
            double rate = Double.parseDouble(parts[8]);
            if (title.isBlank() || !Double.isFinite(rate)) return EMPTY;
            long sampledAt = System.nanoTime();
            if (duration == 0 && current.title.equals(title) && current.artist.equals(artist) && current.durationMs > 0) {
                duration = current.durationMs;
                if (position == 0) position = positionMs(current);
            }
            if (duration > 0) position = Math.min(position, duration);
            byte[] art = parts[6].isEmpty() ? current.art : parts[6].equals("-") ? null : base64.decode(parts[6]);
            return new Track(title, artist, parts[2].equals("Playing") ? "Играет" : "Пауза", position, duration,
                    new String(base64.decode(parts[5]), StandardCharsets.UTF_8), art, parts[7].equals("1"), Math.max(0, rate), sampledAt);
        } catch (IllegalArgumentException ignored) { return EMPTY; }
    }

    public static synchronized boolean control(String command) {
        if (process == null || !process.isAlive()) return false;
        try {
            var input = process.getOutputStream();
            input.write((command + "\n").getBytes(StandardCharsets.US_ASCII));
            input.flush();
            return true;
        } catch (java.io.IOException ignored) { return false; }
    }

    public static synchronized void close() {
        reader = null;
        if (process != null) process.destroyForcibly();
        process = null;
        current = EMPTY;
        lyrics = java.util.List.of();
    }
}
