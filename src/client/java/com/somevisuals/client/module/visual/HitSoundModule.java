package com.somevisuals.client.module.visual;

import com.somevisuals.client.module.Category;
import com.somevisuals.client.module.Module;
import com.somevisuals.client.module.setting.ActionSetting;
import com.somevisuals.client.module.setting.ModeSetting;
import com.somevisuals.client.module.setting.NumberSetting;
import com.somevisuals.client.utility.HitSoundPlayer;
import net.minecraft.client.MinecraftClient;

import java.util.List;

public final class HitSoundModule extends Module {
    private long muteUntilNs;
    private final HitSoundPlayer player = new HitSoundPlayer();
    public final ModeSetting sound = add(new ModeSetting("Sound", "Click", "Bell", "Pop") {
        @Override public List<String> getModes() { return player.sounds(); }
    });
    public final ModeSetting trigger = add(new ModeSetting("Trigger", "All", "Only Crits", "Only Normal"));
    public final NumberSetting volume = add(new NumberSetting("Volume", 1, 0, 2, .05f));
    public final NumberSetting pitch = add(new NumberSetting("Pitch", 1, .5f, 1.5f, .05f));
    public final NumberSetting boost = add(new NumberSetting("Crit Pitch Boost", .25f, 0, .6f, .05f));

    public HitSoundModule() {
        super("Custom Sounds", "Локальный WAV или MP3-звук при ударе", Category.VISUALS);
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

    public void play(boolean critical) {
        if (!isEnabled()) return;
        muteUntilNs = System.nanoTime() + 500_000_000L;
        if (critical && trigger.is("Only Normal") || !critical && trigger.is("Only Crits")) return;
        player.play(sound.get(), volume.get(), pitch.get() + (critical ? boost.get() : 0));
    }

    public boolean muteVanillaAttack(net.minecraft.client.sound.SoundInstance sound) {
        if (!isEnabled() || System.nanoTime() > muteUntilNs) return false;
        var local = MinecraftClient.getInstance().player;
        if (local == null || !sound.getId().getNamespace().equals("minecraft")) return false;
        String path = sound.getId().getPath();
        if (!List.of("entity.player.attack.crit", "entity.player.attack.strong", "entity.player.attack.weak",
                "entity.player.attack.sweep", "entity.player.attack.knockback", "entity.player.attack.nodamage").contains(path)) return false;
        double dx = sound.getX() - local.getX(), dy = sound.getY() - local.getY(), dz = sound.getZ() - local.getZ();
        return dx * dx + dy * dy + dz * dz <= 2.25;
    }

    public void closeAudio() { player.close(); }
}
