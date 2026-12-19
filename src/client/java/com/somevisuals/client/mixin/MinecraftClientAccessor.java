package com.somevisuals.client.mixin;

import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(MinecraftClient.class)
public interface MinecraftClientAccessor {
    @Invoker("doAttack")
    boolean somevisuals$doAttack();

    @Invoker("doItemUse")
    void somevisuals$doItemUse();

    @Accessor("attackCooldown")
    void somevisuals$setAttackCooldown(int cooldown);

    @Accessor("itemUseCooldown")
    void somevisuals$setItemUseCooldown(int cooldown);
}
