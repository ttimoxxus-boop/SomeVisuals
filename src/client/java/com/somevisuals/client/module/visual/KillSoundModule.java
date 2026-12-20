package com.somevisuals.client.module.visual;

import com.somevisuals.client.module.Category;
import com.somevisuals.client.module.Module;
import com.somevisuals.client.module.setting.ActionSetting;
import com.somevisuals.client.module.setting.ModeSetting;
import com.somevisuals.client.module.setting.NumberSetting;
import com.somevisuals.client.utility.HitSoundPlayer;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.player.PlayerEntity;

import java.util.List;

public final class KillSoundModule extends Module {
    private static final String EMPTY = "Нет файлов";
    private final HitSoundPlayer player = new HitSoundPlayer("killsounds");
    public final ModeSetting sound = add(new ModeSetting("Sound", EMPTY) {
        @Override public List<String> getModes() {
            List<String> files = player.sounds();
            return files.isEmpty() ? List.of(EMPTY) : files;
        }
    });
    public final NumberSetting volume = add(new NumberSetting("Volume", 1, 0, 2, .05f));
    public final NumberSetting pitch = add(new NumberSetting("Pitch", 1, .5f, 1.5f, .05f));

    public KillSoundModule() {
        super("Kill Sound", "Свой WAV или MP3-звук при убийстве игрока", Category.VISUALS);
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

    public void onDeath(LivingEntity victim) {
        if (!isEnabled()) return;
        var client = MinecraftClient.getInstance();
        if (client.player == null || victim == client.player || !(victim instanceof PlayerEntity)) return;
        var source = victim.getRecentDamageSource();
        if (source == null || source.getAttacker() != client.player) return;
        player.play(sound.get(), volume.get(), pitch.get());
    }

    public void closeAudio() { player.close(); }
}
