package com.somevisuals.client.utility;

import net.fabricmc.loader.api.FabricLoader;

import java.awt.Desktop;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

public final class MediaLyrics {
    private static final Path FOLDER = FabricLoader.getInstance().getConfigDir().resolve("somevisuals/lyrics");
    private static final String TIME = "(\\d{1,4}):(\\d{2})(?:[.:](\\d{1,3}))?";
    private static final Pattern LINE = Pattern.compile("\\[" + TIME + "\\]");
    private static final Pattern WORD = Pattern.compile("<" + TIME + ">");

    private MediaLyrics() {}

    public record Cue(long time, String text) {}
    public record Line(long time, List<Cue> cues) {
        public String text() {
            var value = new StringBuilder();
            for (var cue : cues) value.append(cue.text());
            return value.toString();
        }
    }

    public static void openFolder() {
        try {
            Files.createDirectories(FOLDER);
            if (Desktop.isDesktopSupported()) Desktop.getDesktop().open(FOLDER.toFile());
        } catch (IOException | UnsupportedOperationException ignored) {}
    }

    public static List<Line> load(String title, String artist) {
        String safeTitle = fileName(title);
        if (safeTitle.isEmpty()) return List.of();
        Path byTitle = FOLDER.resolve(safeTitle + ".lrc");
        Path byArtist = FOLDER.resolve(fileName(artist) + " - " + safeTitle + ".lrc");
        Path file = !artist.isBlank() && Files.isRegularFile(byArtist) ? byArtist : byTitle;
        try {
            return Files.isRegularFile(file) && Files.size(file) <= 256 * 1024 ? parse(Files.readAllLines(file)) : List.of();
        } catch (IOException ignored) { return List.of(); }
    }

    private static String fileName(String value) {
        return value.replaceAll("[\\p{Cntrl}<>:\"/\\\\|?*]", "_").strip();
    }

    static List<Line> parse(List<String> rows) {
        var lines = new ArrayList<Line>();
        long offset = 0;
        for (String row : rows) {
            row = row.replace("\uFEFF", "").strip();
            if (row.startsWith("[offset:") && row.endsWith("]")) {
                try { offset = Long.parseLong(row.substring(8, row.length() - 1).strip()); }
                catch (NumberFormatException ignored) {}
                continue;
            }
            var marker = LINE.matcher(row);
            var starts = new ArrayList<Long>();
            int end = 0;
            while (marker.find() && marker.start() == end) {
                starts.add(time(marker));
                end = marker.end();
            }
            if (starts.isEmpty()) continue;
            String content = row.substring(end);
            for (long start : starts) {
                var cues = new ArrayList<Cue>();
                var words = WORD.matcher(content);
                long at = start;
                int textStart = 0;
                while (words.find()) {
                    if (textStart < words.start()) cues.add(new Cue(at, content.substring(textStart, words.start())));
                    at = Math.max(at, time(words) + start - starts.getFirst());
                    textStart = words.end();
                }
                if (textStart < content.length()) cues.add(new Cue(at, content.substring(textStart)));
                lines.add(new Line(start, List.copyOf(cues)));
            }
        }
        if (offset != 0) {
            long shift = Math.clamp(offset, -600_000, 600_000);
            lines.replaceAll(line -> new Line(line.time() + shift, line.cues().stream()
                    .map(cue -> new Cue(cue.time() + shift, cue.text())).toList()));
        }
        lines.sort(Comparator.comparingLong(Line::time));
        return List.copyOf(lines);
    }

    private static long time(MatchResult marker) {
        String fraction = marker.group(3);
        return Long.parseLong(marker.group(1)) * 60_000 + Long.parseLong(marker.group(2)) * 1000
                + (fraction == null ? 0 : Integer.parseInt((fraction + "00").substring(0, 3)));
    }
}
