package com.somevisuals.client.mixin;

import net.minecraft.client.gui.screen.world.WorldIcon;
import net.minecraft.client.gui.screen.world.WorldListWidget;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(WorldListWidget.WorldEntry.class)
public interface WorldPreviewIconAccessor {
    @Accessor("icon") WorldIcon somevisuals$icon();
}
