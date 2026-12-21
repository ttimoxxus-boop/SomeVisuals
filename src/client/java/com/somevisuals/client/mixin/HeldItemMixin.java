package com.somevisuals.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.somevisuals.client.module.ModuleManager;
import com.somevisuals.client.module.visual.HandAnimationsModule.Preset;
import com.somevisuals.client.util.Anim;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.item.HeldItemRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.Item;
import net.minecraft.item.ItemDisplayContext;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.item.consume.UseAction;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.util.Arm;
import net.minecraft.util.Hand;
import net.minecraft.util.math.RotationAxis;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(HeldItemRenderer.class)
abstract class HeldItemMixin {
    @Unique private AbstractClientPlayerEntity somevisuals$player;
    @Unique private Item somevisuals$item;
    @Unique private float somevisuals$anim = 1f;
    @Unique private float somevisuals$prevSwing;
    @Unique private long somevisuals$lastNs = System.nanoTime();

    @WrapMethod(method = "renderFirstPersonItem")
    private void somevisuals$viewModel(AbstractClientPlayerEntity player, float delta, float pitch, Hand hand,
            float swing, ItemStack stack, float equip, MatrixStack matrices, OrderedRenderCommandQueue queue,
            int light, Operation<Void> original) {
        if (!somevisuals$positionable(player, hand, stack)) {
            if (hand == Hand.MAIN_HAND) somevisuals$resetSwing();
            original.call(player, delta, pitch, hand, swing, stack, equip, matrices, queue, light);
            return;
        }

        var settings = ModuleManager.HAND_ANIMATIONS;
        float side = player.getMainArm() == Arm.RIGHT ? 1 : -1;
        if (settings.animate.get()) somevisuals$updateAnim(player, stack, swing);
        else somevisuals$resetSwing();
        matrices.push();
        try {
            matrices.translate(settings.horizontal.get() * side, settings.vertical.get(), settings.depth.get());
            matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(settings.rotX.get()));
            matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(settings.rotY.get() * side));
            matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(settings.rotZ.get() * side));
            original.call(player, delta, pitch, hand, settings.animate.get() ? 0f : swing, stack,
                    settings.animate.get() ? 0f : equip, matrices, queue, light);
        } finally {
            matrices.pop();
        }
    }

    @WrapOperation(method = "renderFirstPersonItem", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/render/item/HeldItemRenderer;applyEquipOffset(Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/util/Arm;F)V"))
    private void somevisuals$equip(HeldItemRenderer renderer, MatrixStack matrices, Arm arm, float progress,
            Operation<Void> original, AbstractClientPlayerEntity player, float delta, float pitch, Hand hand,
            float swing, ItemStack stack) {
        if (!somevisuals$eligible(player, hand, stack)) original.call(renderer, matrices, arm, progress);
    }

    // In 1.21.11 swingArm owns both the vanilla swing translation and applySwingOffset.
    @WrapOperation(method = "renderFirstPersonItem", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/render/item/HeldItemRenderer;swingArm(FLnet/minecraft/client/util/math/MatrixStack;ILnet/minecraft/util/Arm;)V"))
    private void somevisuals$swing(HeldItemRenderer renderer, float progress, MatrixStack matrices, int side, Arm arm,
            Operation<Void> original, AbstractClientPlayerEntity player, float delta, float pitch, Hand hand,
            float swing, ItemStack stack) {
        if (!somevisuals$eligible(player, hand, stack)) {
            original.call(renderer, progress, matrices, side, arm);
        }
    }

    @WrapOperation(method = "renderFirstPersonItem", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/render/item/HeldItemRenderer;renderItem(Lnet/minecraft/entity/LivingEntity;Lnet/minecraft/item/ItemStack;Lnet/minecraft/item/ItemDisplayContext;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;I)V"))
    private void somevisuals$scale(HeldItemRenderer renderer, LivingEntity entity, ItemStack item, ItemDisplayContext display,
            MatrixStack matrices, OrderedRenderCommandQueue queue, int light, Operation<Void> original,
            AbstractClientPlayerEntity player, float delta, float pitch, Hand hand) {
        if (somevisuals$positionable(player, hand, item)) {
            float side = player.getMainArm() == Arm.RIGHT ? 1f : -1f;
            if (ModuleManager.HAND_ANIMATIONS.animate.get()) somevisuals$applyAttackPose(matrices, side);
            float scale = ModuleManager.HAND_ANIMATIONS.scale.get();
            matrices.scale(scale, scale, scale);
        }
        original.call(renderer, entity, item, display, matrices, queue, light);
    }

    @Unique
    private static boolean somevisuals$eligible(AbstractClientPlayerEntity player, Hand hand, ItemStack stack) {
        return ModuleManager.HAND_ANIMATIONS.animate.get() && somevisuals$positionable(player, hand, stack);
    }

    @Unique
    private static boolean somevisuals$positionable(AbstractClientPlayerEntity player, Hand hand, ItemStack stack) {
        var settings = ModuleManager.HAND_ANIMATIONS;
        return settings.isEnabled() && hand == Hand.MAIN_HAND && !stack.isEmpty()
                && !player.isUsingSpyglass() && !(player.isUsingItem() && player.getActiveHand() == hand)
                && !stack.isOf(Items.FILLED_MAP) && stack.getUseAction() == UseAction.NONE
                && (!settings.onlySword.get() || stack.isIn(ItemTags.SWORDS));
    }

    @Unique
    private void somevisuals$updateAnim(AbstractClientPlayerEntity player, ItemStack stack, float swingProgress) {
        if (somevisuals$player != player || somevisuals$item != stack.getItem()) {
            somevisuals$resetSwing();
            somevisuals$player = player;
            somevisuals$item = stack.getItem();
        }
        long now = System.nanoTime();
        float dt = Math.min((now - somevisuals$lastNs) / 1_000_000_000f, .05f);
        somevisuals$lastNs = now;
        float swing = player.preferredHand == Hand.OFF_HAND ? 0f : swingProgress;
        boolean started = player.handSwinging && swing > 0f
                && (somevisuals$prevSwing == 0f || swing < somevisuals$prevSwing - .1f);
        somevisuals$prevSwing = swing;
        if (started) {
            somevisuals$anim = 0f;
        } else {
            float durationSec = ModuleManager.HAND_ANIMATIONS.swingDuration.get();
            somevisuals$anim = Math.min(1f, somevisuals$anim + dt / durationSec);
        }
    }

    @Unique
    private void somevisuals$resetSwing() {
        somevisuals$anim = 1f;
        somevisuals$prevSwing = 0f;
        somevisuals$lastNs = System.nanoTime();
    }

    @Unique
    private void somevisuals$applyAttackPose(MatrixStack matrices, float side) {
        // Fixed grip position; no equip dip or vanilla swing matrices enter this path.
        matrices.translate(.56f * side, -.52f, -.72f);
        switch (Preset.valueOf(ModuleManager.HAND_ANIMATIONS.mode.get())) {
            case Swipe -> {
                float anim = somevisuals$anim;
                if (anim >= 1f) return;
                float p = .20f;
                float k = anim < p ? 1f - (float) Math.pow(1f - anim / p, 3) : 1f - (anim - p) / (1f - p);
                k = Math.clamp(k, 0f, 1f);
                matrices.translate(-.26f * side * k, -.06f * k, -.10f * k);
                matrices.translate(0, -.18f, 0);
                matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-78f * k));
                matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(42f * side * k));
                matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(58f * side * k));
                matrices.translate(0, .18f, 0);
            }
            case Tap -> {
                float anim = somevisuals$anim;
                if (anim >= 1f) return;
                float pulse = anim < .15f ? anim / .15f
                        : anim < .35f ? 1f : Math.max(0f, 1f - (anim - .35f) / .65f);
                matrices.translate(0, .01f * pulse, -.32f * pulse);
                matrices.translate(0, -.18f, 0);
                matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-14f * pulse));
                matrices.translate(0, .18f, 0);
            }
            case Spin -> {
                float anim = somevisuals$anim;
                if (anim >= 1f) return;
                float spin = 1f - (float) Math.pow(1f - anim, 4);
                float lift = (float) Math.sin(anim * Math.PI);
                matrices.translate(0, .04f * lift, -.12f * lift);
                matrices.translate(0, -.14f, 0);
                matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-360f * spin));
                matrices.translate(0, .14f, 0);
            }
            case Flick -> {
                float anim = somevisuals$anim;
                if (anim >= 1f) return;
                float out = anim < .28f ? Anim.easeOutCubic(anim / .28f)
                        : 1f - (float) Math.pow((anim - .28f) / .72f, 2);
                float k = Math.clamp(out, 0f, 1f);
                matrices.translate(.06f * side * k, .04f * k, -.24f * k);
                matrices.translate(0, -.18f, 0);
                matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-58f * side * k));
                matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(38f * side * k));
                matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-18f * k));
                matrices.translate(0, .18f, 0);
            }
            case Slash -> {
                float anim = somevisuals$anim;
                if (anim >= 1f) return;
                float k = (float) Math.sin(anim * Math.PI);
                float sweep = 1f - anim;
                matrices.translate((.20f * sweep - .04f) * side, (.14f - .10f * anim) * k, -.20f * k);
                matrices.translate(0, -.18f, 0);
                matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees((70f - 120f * anim) * side * k));
                matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-30f * k));
                matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(26f * side * k));
                matrices.translate(0, .18f, 0);
            }
            case Stab -> {
                float anim = somevisuals$anim;
                if (anim >= 1f) return;
                float k = anim < .22f ? Anim.easeOutCubic(anim / .22f)
                        : anim < .45f ? 1f : 1f - Anim.easeOutCubic((anim - .45f) / .55f);
                k = Math.clamp(k, 0f, 1f);
                matrices.translate(.10f * side * k, .02f * k, -.34f * k);
                matrices.translate(0, -.16f, 0);
                matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(-16f * k));
                matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(14f * side * k));
                matrices.translate(0, .16f, 0);
            }
            case Slam -> {
                float anim = somevisuals$anim;
                if (anim >= 1f) return;
                float up = anim < .32f ? Anim.easeOutCubic(anim / .32f)
                        : 1f - (float) Math.pow((anim - .32f) / .68f, 2);
                float down = anim < .32f ? 0f : (float) Math.sin(Math.min(1f, (anim - .32f) / .45f) * Math.PI);
                up = Math.clamp(up, 0f, 1f);
                down = Math.clamp(down, 0f, 1f);
                matrices.translate(0, .16f * up - .18f * down, -.10f * up - .22f * down);
                matrices.translate(0, -.18f, 0);
                matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(55f * up - 95f * down));
                matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(-12f * side * down));
                matrices.translate(0, .18f, 0);
            }
            case Twirl -> {
                float anim = somevisuals$anim;
                if (anim >= 1f) return;
                float lift = (float) Math.sin(anim * Math.PI);
                float spin = 1f - (float) Math.pow(1f - anim, 3);
                matrices.translate(.14f * lift * side, .09f * lift, -.14f * lift);
                matrices.translate(0, -.16f, 0);
                matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(-360f * spin * side));
                matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(32f * lift * side));
                matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(18f * lift));
                matrices.translate(0, .16f, 0);
            }
        }
    }
}
