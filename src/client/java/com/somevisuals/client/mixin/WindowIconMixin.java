package com.somevisuals.client.mixin;

import com.somevisuals.client.SomeVisualsClient;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.client.util.Icons;
import net.minecraft.client.util.Window;
import net.minecraft.resource.ResourcePack;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWImage;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

@Mixin(Window.class)
abstract class WindowIconMixin {
    @Inject(method = "setIcon", at = @At("TAIL"))
    private void somevisuals$customIcon(ResourcePack pack, Icons icons, CallbackInfo ci) {
        apply((Window) (Object) this);
    }

    private static void apply(Window window) {
        int platform = GLFW.glfwGetPlatform();
        if (platform != GLFW.GLFW_PLATFORM_WIN32 && platform != GLFW.GLFW_PLATFORM_X11) return;
        int[] sizes = {256, 64, 48, 32, 16};
        List<ByteBuffer> buffers = new ArrayList<>();
        try (InputStream in = WindowIconMixin.class.getResourceAsStream("/assets/somevisuals/textures/logo.png")) {
            if (in == null) return;
            try (NativeImage source = NativeImage.read(in)) {
                try (MemoryStack stack = MemoryStack.stackPush()) {
                    GLFWImage.Buffer images = GLFWImage.malloc(sizes.length, stack);
                    for (int i = 0; i < sizes.length; i++) {
                        int size = sizes[i];
                        NativeImage image = source.getWidth() == size && source.getHeight() == size ? source : scale(source, size);
                        try {
                            ByteBuffer pixels = MemoryUtil.memAlloc(size * size * 4);
                            buffers.add(pixels);
                            pixels.asIntBuffer().put(image.copyPixelsAbgr());
                            images.position(i);
                            images.width(size);
                            images.height(size);
                            images.pixels(pixels);
                        } finally {
                            if (image != source) image.close();
                        }
                    }
                    images.position(0);
                    GLFW.glfwSetWindowIcon(window.getHandle(), images);
                }
            }
        } catch (Exception e) {
            SomeVisualsClient.LOGGER.warn("Failed to set window icon", e);
        } finally {
            for (ByteBuffer buffer : buffers) MemoryUtil.memFree(buffer);
        }
    }

    private static NativeImage scale(NativeImage source, int size) {
        NativeImage scaled = new NativeImage(size, size, false);
        int sw = source.getWidth(), sh = source.getHeight();
        for (int y = 0; y < size; y++) {
            int y0 = y * sh / size;
            int y1 = Math.max(y0 + 1, (y + 1) * sh / size);
            for (int x = 0; x < size; x++) {
                int x0 = x * sw / size;
                int x1 = Math.max(x0 + 1, (x + 1) * sw / size);
                long a = 0, r = 0, g = 0, b = 0;
                int n = 0;
                for (int sy = y0; sy < y1; sy++) {
                    for (int sx = x0; sx < x1; sx++) {
                        int pixel = source.getColorArgb(sx, sy);
                        int alpha = pixel >>> 24;
                        a += alpha;
                        r += ((pixel >> 16) & 255) * alpha;
                        g += ((pixel >> 8) & 255) * alpha;
                        b += (pixel & 255) * alpha;
                        n++;
                    }
                }
                if (a == 0) {
                    scaled.setColorArgb(x, y, 0);
                } else {
                    int alpha = (int) (a / n);
                    int color = ((int) (r / a) << 16) | ((int) (g / a) << 8) | (int) (b / a);
                    scaled.setColorArgb(x, y, (alpha << 24) | color);
                }
            }
        }
        return scaled;
    }
}
