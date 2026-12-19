package com.somevisuals.client.mixin;

import net.minecraft.client.network.ClientPlayerInteractionManager;
import net.minecraft.util.math.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ClientPlayerInteractionManager.class)
public interface BreakingProgressAccessor {
    @Accessor("currentBreakingPos") BlockPos somevisuals$breakingPos();
    @Accessor("currentBreakingProgress") float somevisuals$breakingProgress();
}
