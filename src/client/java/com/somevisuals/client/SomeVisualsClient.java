package com.somevisuals.client;

import com.somevisuals.client.gui.ClickGuiScreen;
import com.somevisuals.client.gui.LicenseScreen;
import com.somevisuals.client.hud.HudManager;
import com.somevisuals.client.license.LicenseManager;
import com.somevisuals.client.module.Module;
import com.somevisuals.client.module.ModuleManager;
import com.somevisuals.client.render.WorldEffects;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.util.Identifier;
import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashSet;
import java.util.Set;

public class SomeVisualsClient implements ClientModInitializer {

    public static final String MOD_ID = "somevisuals";
    public static final Logger LOGGER = LoggerFactory.getLogger("SomeVisuals");

    private static final KeyBinding.Category CATEGORY = KeyBinding.Category.create(Identifier.of(MOD_ID, "main"));
    private static final Set<Integer> HELD_KEYS = new HashSet<>();
    private static KeyBinding clickGuiKey;

    @Override
    public void onInitializeClient() {
        LicenseManager.initialize();
        ModuleManager.init();
        HudManager.register();
        Config.load();
        ModuleManager.HIT_SOUND.refresh();
        ModuleManager.TOTEM_SOUND.refresh();
        ModuleManager.KILL_SOUND.refresh();
        WorldEffects.register();
        com.somevisuals.client.utility.ChatTools.register();
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            com.somevisuals.client.utility.DiscordPresence.stop();
            Config.save();
            ModuleManager.HIT_SOUND.closeAudio();
            ModuleManager.TOTEM_SOUND.closeAudio();
            ModuleManager.KILL_SOUND.closeAudio();
            com.somevisuals.client.render.MotionBlurEffect.close();
            com.somevisuals.client.render.ClientLogo.close();
        });
        ClientLifecycleEvents.CLIENT_STARTED.register(client ->
                com.somevisuals.client.utility.DiscordPresence.start());

        clickGuiKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
                "key.somevisuals.clickgui", InputUtil.Type.KEYSYM, GLFW.GLFW_KEY_RIGHT_SHIFT, CATEGORY));

        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            LicenseManager.tick();
            if (!LicenseManager.isLicensed()) {
                if (!(client.currentScreen instanceof LicenseScreen)) {
                    client.setScreen(new LicenseScreen());
                }
                return;
            }
            while (clickGuiKey.wasPressed()) {
                if (client.currentScreen == null) client.setScreen(new ClickGuiScreen());
            }
            handleModuleBinds(client);
            ModuleManager.FAST_EXP.tick(client);
            ModuleManager.TAPE_MOUSE.tick(client);
            ModuleManager.PLAYER_TRACER.tick(client);
            com.somevisuals.client.render.HitTint.tick(client);
            Config.flushPending();
        });
    }

    private static void handleModuleBinds(MinecraftClient client) {
        Set<Integer> pressed = new HashSet<>();
        for (Module module : ModuleManager.all()) {
            int key = module.getKey();
            if (key == GLFW.GLFW_KEY_UNKNOWN) continue;
            if (InputUtil.isKeyPressed(client.getWindow(), key)) {
                pressed.add(key);
                if (!HELD_KEYS.contains(key) && client.currentScreen == null) module.onBind();
            }
        }
        HELD_KEYS.clear();
        HELD_KEYS.addAll(pressed);
    }

    public static int clickGuiKey() {
        return KeyBindingHelper.getBoundKeyOf(clickGuiKey).getCode();
    }

}
