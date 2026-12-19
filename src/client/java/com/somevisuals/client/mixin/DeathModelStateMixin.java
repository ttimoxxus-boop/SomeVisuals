package com.somevisuals.client.mixin;

import com.somevisuals.client.render.DeathModelState;
import net.minecraft.client.render.entity.state.LivingEntityRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(LivingEntityRenderState.class)
abstract class DeathModelStateMixin implements DeathModelState {
    @Unique private boolean somevisuals$deathModelHidden;

    @Override public void somevisuals$setDeathModelHidden(boolean hidden) { somevisuals$deathModelHidden = hidden; }
    @Override public boolean somevisuals$isDeathModelHidden() { return somevisuals$deathModelHidden; }
}
