package com.somevisuals.client.mixin;

import net.minecraft.entity.player.ItemCooldownManager;
import net.minecraft.util.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.Map;

@Mixin(ItemCooldownManager.class)
public interface CooldownAccess {
    @Accessor("entries") Map<Identifier, ?> somevisuals$entries();
    @Accessor("tick") int somevisuals$tick();

    @Mixin(targets = "net.minecraft.entity.player.ItemCooldownManager$Entry")
    interface Entry {
        @Accessor("startTick") int somevisuals$start();
        @Accessor("endTick") int somevisuals$end();
    }
}
