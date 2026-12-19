package com.somevisuals.client.mixin;

import net.minecraft.client.render.entity.AgeableMobEntityRenderer;
import net.minecraft.client.render.entity.model.EntityModel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(AgeableMobEntityRenderer.class)
public interface AnimalModelAccess {
    @Accessor("adultModel") EntityModel<?> somevisuals$adultModel();
    @Accessor("babyModel") EntityModel<?> somevisuals$babyModel();
}
