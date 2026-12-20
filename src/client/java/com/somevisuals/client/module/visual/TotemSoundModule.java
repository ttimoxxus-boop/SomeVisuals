package com.somevisuals.client.module.visual;

import com.somevisuals.client.module.Category;
import com.somevisuals.client.module.Module;
import com.somevisuals.client.module.setting.ActionSetting;
import com.somevisuals.client.module.setting.ModeSetting;
import com.somevisuals.client.module.setting.NumberSetting;
import com.somevisuals.client.utility.HitSoundPlayer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.sound.SoundInstance;

import java.util.List;

public final class TotemSoundModule extends Module {
    private static final String EMPTY = "Нет файлов";
    private long muteUntilNs;
    private final HitSoundPlayer player = new HitSoundPlayer("totemsounds");
    public final ModeSetting sound = add(new ModeSetting("Sound", EMPTY) {
        @Override public List<String> getModes() {
            List<String> files = player.sounds();
            return files.isEmpty() ? List.of(EMPTY) : files;
        }
    });
    public final NumberSetting volume = add(new NumberSetting("Volume", 1, 0, 2, .05f));
    public final NumberSetting pitch = add(new NumberSetting("Pitch", 1, .5f, 1.5f, .05f));

    public TotemSoundModule() {
        super("Totem Sound", "Свой WAV или MP3-звук при использовании тотема", Category.VISUALS);
        add(new ActionSetting("Add Sound", this::pickSound),
                new ActionSetting("Refresh Sounds", this::refresh), new ActionSetting("Open Folder", player::openFolder));
    }

    public void refresh() {
        var client = MinecraftClient.getInstance();
        player.refresh(() -> client.execute(() -> {
            if (!sound.getModes().contains(sound.get())) sound.set(sound.getModes().getFirst());
        }));
    }

    public void pickSound() {
        var client = MinecraftClient.getInstance();
        player.importSounds(imported -> client.execute(() -> {
            if (imported != null && sound.getModes().contains(imported)) sound.set(imported);
            else if (!sound.getModes().contains(sound.get())) sound.set(sound.getModes().getFirst());
        }));
    }

    public void play() {
        if (!isEnabled()) return;
        String name = sound.get();
        if (!player.has(name)) return;
        muteUntilNs = System.nanoTime() + 500_000_000L;
        player.play(name, volume.get(), pitch.get());
    }

    public boolean muteVanillaTotem(SoundInstance instance) {
        if (!isEnabled() || System.nanoTime() > muteUntilNs) return false;
        var local = MinecraftClient.getInstance().player;
        if (local == null || !instance.getId().getNamespace().equals("minecraft")
                || !instance.getId().getPath().equals("item.totem.use")) return false;
        double dx = instance.getX() - local.getX();
        double dy = instance.getY() - local.getY();
        double dz = instance.getZ() - local.getZ();
        return dx * dx + dy * dy + dz * dz <= 4;
    }

    public void closeAudio() { player.close(); }
}
