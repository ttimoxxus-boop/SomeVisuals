package com.somevisuals.client.utility;

import com.somevisuals.client.SomeVisualsClient;
import net.fabricmc.loader.api.FabricLoader;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.FloatControl;
import javax.sound.sampled.SourceDataLine;
import java.awt.Desktop;
import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public final class HitSoundPlayer {
    private static final List<String> PRESETS = List.of("Click", "Bell", "Pop", "Glass", "Chime", "Metal", "Bass", "Blip", "Wood", "Crystal");
    private static final int MAX_PCM = 2 * 1024 * 1024;
    private static final int MAX_CACHE = 32 * 1024 * 1024;
    private final Path folder;
    private final List<String> presets;
    private final String presetResource;
    private final ThreadPoolExecutor loader = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(4), task -> daemon("Some Visuals sound loader", task), new ThreadPoolExecutor.DiscardPolicy());
    private final ThreadPoolExecutor voices = new ThreadPoolExecutor(0, 8, 10, TimeUnit.SECONDS,
            new SynchronousQueue<>(), task -> daemon("Some Visuals sound voice", task), new ThreadPoolExecutor.DiscardPolicy());
    private volatile Bank bank;

    public HitSoundPlayer() { this("hitsounds", PRESETS, "hitsound"); }

    public HitSoundPlayer(String folder) { this(folder, List.of(), null); }

    private HitSoundPlayer(String folder, List<String> presets, String presetResource) {
        this.folder = FabricLoader.getInstance().getConfigDir().resolve("somevisuals").resolve(folder);
        this.presets = presets;
        this.presetResource = presetResource;
        bank = new Bank(presets, Map.of());
    }

    private record Sample(AudioFormat format, byte[] pcm) {}
    private record Bank(List<String> names, Map<String, Sample> samples) {}

    public List<String> sounds() { return bank.names; }

    public boolean has(String name) { return bank.samples.containsKey(name); }

    public void refresh(Runnable onReady) {
        loader.execute(() -> {
            var samples = new LinkedHashMap<String, Sample>();
            if (presetResource != null) {
                for (String preset : presets) {
                    String path = "/assets/somevisuals/sounds/" + presetResource + "/" + preset.toLowerCase(Locale.ROOT) + ".wav";
                    try (InputStream stream = HitSoundPlayer.class.getResourceAsStream(path)) {
                        if (stream != null) samples.put(preset, decode(stream));
                    } catch (Exception e) {
                        SomeVisualsClient.LOGGER.warn("Cannot load sound preset {}", preset, e);
                    }
                }
            }
            try {
                Files.createDirectories(folder);
                int cached = 0;
                try (var paths = Files.list(folder)) {
                    for (Path path : paths.filter(Files::isRegularFile).filter(p -> p.getFileName().toString()
                            .toLowerCase(Locale.ROOT).endsWith(".wav")).sorted().toList()) {
                        try (InputStream stream = Files.newInputStream(path)) {
                            Sample sample = decode(stream);
                            if (cached + sample.pcm.length > MAX_CACHE) {
                                SomeVisualsClient.LOGGER.warn("Sound cache is full; skipping remaining WAV files");
                                break;
                            }
                            samples.put(path.getFileName().toString(), sample);
                            cached += sample.pcm.length;
                        } catch (Exception e) {
                            SomeVisualsClient.LOGGER.warn("Cannot load sound file {}: {}", path.getFileName(), e.toString());
                        }
                    }
                }
            } catch (IOException e) {
                SomeVisualsClient.LOGGER.warn("Cannot read sound folder", e);
            }
            var names = new java.util.ArrayList<>(presets);
            for (String name : samples.keySet()) if (!presets.contains(name)) names.add(name);
            bank = new Bank(List.copyOf(names), Map.copyOf(samples));
            onReady.run();
        });
    }

    public void openFolder() {
        loader.execute(() -> {
            try {
                Files.createDirectories(folder);
                Desktop.getDesktop().open(folder.toFile());
            } catch (Exception e) {
                SomeVisualsClient.LOGGER.warn("Cannot open sound folder {}", folder, e);
            }
        });
    }

    public boolean play(String name, float volume, float pitch) {
        Sample sample = bank.samples.get(name);
        if (sample == null || volume <= 0) return false;
        voices.execute(() -> {
            try (SourceDataLine line = AudioSystem.getSourceDataLine(sample.format)) {
                line.open(sample.format);
                float softwareGain = volume;
                if (line.isControlSupported(FloatControl.Type.MASTER_GAIN)) {
                    var gain = (FloatControl) line.getControl(FloatControl.Type.MASTER_GAIN);
                    float db = (float) (20 * Math.log10(volume));
                    float applied = Math.clamp(db, gain.getMinimum(), gain.getMaximum());
                    gain.setValue(applied);
                    softwareGain = (float) Math.pow(10, (db - applied) / 20);
                }
                byte[] pitched = resample(sample, pitch, softwareGain);
                line.start();
                line.write(pitched, 0, pitched.length);
                line.drain();
            } catch (Exception e) {
                SomeVisualsClient.LOGGER.debug("Cannot play custom sound {}", name, e);
            }
        });
        return true;
    }

    private static Sample decode(InputStream stream) throws Exception {
        try (AudioInputStream audio = AudioSystem.getAudioInputStream(new BufferedInputStream(stream))) {
            var format = audio.getFormat();
            int channels = format.getChannels();
            if (channels < 1 || channels > 2 || format.getSampleRate() <= 0) throw new IOException("Expected mono or stereo WAV");
            var pcm = new AudioFormat(format.getSampleRate(), 16, channels, true, false);
            try (AudioInputStream decoded = AudioSystem.getAudioInputStream(pcm, audio)) {
                byte[] bytes = decoded.readNBytes(MAX_PCM + pcm.getFrameSize());
                if (bytes.length == 0 || bytes.length > MAX_PCM) throw new IOException("Empty WAV or decoded audio exceeds 2 MiB");
                return new Sample(pcm, bytes);
            }
        }
    }

    private static byte[] resample(Sample sample, float pitch, float gain) {
        int stride = sample.format.getFrameSize();
        int frames = sample.pcm.length / stride;
        int count = (int) Math.ceil(frames / (double) pitch);
        byte[] output = new byte[count * stride];
        for (int frame = 0; frame < count; frame++) {
            double position = Math.min(frames - 1, frame * (double) pitch);
            int first = (int) position, second = Math.min(first + 1, frames - 1);
            double fraction = position - first;
            for (int channel = 0; channel < stride; channel += 2) {
                int a = pcm16(sample.pcm, first * stride + channel), b = pcm16(sample.pcm, second * stride + channel);
                int value = Math.clamp((int) Math.round((a + (b - a) * fraction) * gain), -32768, 32767);
                int index = frame * stride + channel;
                output[index] = (byte) value;
                output[index + 1] = (byte) (value >> 8);
            }
        }
        return output;
    }

    private static short pcm16(byte[] data, int offset) {
        return (short) ((data[offset] & 255) | data[offset + 1] << 8);
    }

    private static Thread daemon(String name, Runnable task) {
        var thread = new Thread(task, name);
        thread.setDaemon(true);
        return thread;
    }

    public void close() {
        loader.shutdownNow();
        voices.shutdownNow();
    }
}
