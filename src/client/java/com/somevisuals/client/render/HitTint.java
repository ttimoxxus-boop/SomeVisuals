package com.somevisuals.client.render;

import com.somevisuals.client.module.ModuleManager;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.texture.NativeImageBackedTexture;

public final class HitTint {
    private static NativeImageBackedTexture last;
    private static final int[] original = new int[128];
    private static Integer applied;

    private HitTint() {}

    public static void tick(MinecraftClient client) {
        Integer color = ModuleManager.HIT.active() ? ModuleManager.HIT.tint.get() : null;
        if (color == null && applied == null) return;
        var texture = client.gameRenderer.getOverlayTexture().texture;
        var image = texture.getImage();
        if (image == null) return;
        if (last != texture) {
            last = texture;
            applied = null;
            for (int i = 0; i < 128; i++) original[i] = image.getColorArgb(i % 16, i / 16);
        }
        if (java.util.Objects.equals(applied, color)) return;
        // Minecraft mixes back to the base texture as overlay alpha increases.
        for (int i = 0; i < 128; i++) image.setColorArgb(i % 16, i / 16, color == null ? original[i] : color ^ 0xFF000000);
        texture.upload();
        applied = color;
    }
}
