package com.somevisuals.client.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.somevisuals.client.module.ModuleManager;
import com.somevisuals.client.module.visual.HandAnimationsModule.Preset;
import net.minecraft.client.network.AbstractClientPlayerEntity;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.item.HeldItemRenderer;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.LivingEntity;
import net.minecraft.item.ItemDisplayContext;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.util.Arm;
import net.minecraft.util.Hand;
import net.minecraft.util.math.RotationAxis;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(HeldItemRenderer.class)
abstract class HeldItemMixin {
    @org.spongepowered.asm.mixin.Shadow @org.spongepowered.asm.mixin.Final private net.minecraft.client.MinecraftClient client;
    @Unique private final double[] somevisuals$swingStart = {Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY};
    @Unique private final float[] somevisuals$lastSwing = new float[2];
    @Unique private AbstractClientPlayerEntity somevisuals$player;

    @WrapOperation(method = "updateHeldItems", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/render/item/HeldItemRenderer;shouldSkipHandAnimationOnSwap(Lnet/minecraft/item/ItemStack;Lnet/minecraft/item/ItemStack;)Z", ordinal = 0))
    private boolean somevisuals$skipMainSwap(HeldItemRenderer renderer, ItemStack previous, ItemStack next, Operation<Boolean> original) {
        return somevisuals$skipSwap(Hand.MAIN_HAND, previous, next) || original.call(renderer, previous, next);
    }

    @WrapOperation(method = "updateHeldItems", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/render/item/HeldItemRenderer;shouldSkipHandAnimationOnSwap(Lnet/minecraft/item/ItemStack;Lnet/minecraft/item/ItemStack;)Z", ordinal = 1))
    private boolean somevisuals$skipOffSwap(HeldItemRenderer renderer, ItemStack previous, ItemStack next, Operation<Boolean> original) {
        return somevisuals$skipSwap(Hand.OFF_HAND, previous, next) || original.call(renderer, previous, next);
    }

    @Unique private boolean somevisuals$skipSwap(Hand hand, ItemStack previous, ItemStack next) {
        var settings = ModuleManager.HAND_ANIMATIONS;
        return client.player != null && settings.noEquipReset.get()
                && !previous.isOf(Items.FILLED_MAP) && !next.isOf(Items.FILLED_MAP)
                && somevisuals$eligible(client.player, hand, next.isEmpty() ? previous : next);
    }

    @WrapMethod(method = "renderFirstPersonItem")
    private void somevisuals$viewModel(AbstractClientPlayerEntity player, float delta, float pitch, Hand hand,
            float swing, ItemStack stack, float equip, MatrixStack matrices, OrderedRenderCommandQueue queue,
            int light, Operation<Void> original) {
        if (somevisuals$player != player) {
            somevisuals$player = player;
            java.util.Arrays.fill(somevisuals$swingStart, Double.NEGATIVE_INFINITY);
            java.util.Arrays.fill(somevisuals$lastSwing, 0);
        }
        if (!somevisuals$eligible(player, hand, stack)) {
            somevisuals$resetSwing(hand);
            original.call(player, delta, pitch, hand, swing, stack, equip, matrices, queue, light);
            return;
        }
        var settings = ModuleManager.HAND_ANIMATIONS;
        float side = (player.getMainArm() == Arm.RIGHT) == (hand == Hand.MAIN_HAND) ? 1 : -1;
        matrices.push();
        try {
            matrices.translate(settings.horizontal.get() * side, settings.vertical.get(), settings.depth.get());
            matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(settings.rotX.get()));
            matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(settings.rotY.get() * side));
            matrices.multiply(RotationAxis.POSITIVE_Z.rotationDegrees(settings.rotZ.get() * side));
            original.call(player, delta, pitch, hand, swing, stack, settings.noEquipReset.get() ? 0f : equip, matrices, queue, light);
        } finally {
            matrices.pop();
        }
    }

    @WrapOperation(method = "renderFirstPersonItem", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/render/item/HeldItemRenderer;swingArm(FLnet/minecraft/client/util/math/MatrixStack;ILnet/minecraft/util/Arm;)V"))
    private void somevisuals$swing(HeldItemRenderer renderer, float progress, MatrixStack matrices, int direction, Arm arm,
            Operation<Void> original, AbstractClientPlayerEntity player, float delta, float pitch, Hand hand,
            float swing, ItemStack stack) {
        var settings = ModuleManager.HAND_ANIMATIONS;
        if (!settings.customSwing() || !somevisuals$eligible(player, hand, stack)) {
            somevisuals$resetSwing(hand);
            original.call(renderer, progress, matrices, direction, arm);
            return;
        }
        // On 1.21.11 swingArm owns both vanilla translation and applySwingOffset.
        original.call(renderer, 0f, matrices, direction, arm);
        int i = hand.ordinal();
        double now = (double) player.age + delta;
        int duration = Math.max(1, ((HandSwingDurationMixin) player).somevisuals$getHandSwingDuration());
        boolean moving = progress > 0 && progress < 1 && player.preferredHand == hand;
        if (moving && (somevisuals$lastSwing[i] == 0 || progress < somevisuals$lastSwing[i] - .05f)) {
            somevisuals$swingStart[i] = now - progress * duration;
        }
        somevisuals$lastSwing[i] = moving ? progress : 0;
        float t = (float) ((now - somevisuals$swingStart[i]) * settings.swingSpeed.get() / duration);
        if (t > 0 && t < 1) Preset.valueOf(settings.mode.get()).apply(matrices, arm, t, settings.strength.get() / 100f);
    }

    @WrapOperation(method = "renderFirstPersonItem", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/render/item/HeldItemRenderer;renderItem(Lnet/minecraft/entity/LivingEntity;Lnet/minecraft/item/ItemStack;Lnet/minecraft/item/ItemDisplayContext;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;I)V"))
    private void somevisuals$scale(HeldItemRenderer renderer, LivingEntity entity, ItemStack item, ItemDisplayContext display,
            MatrixStack matrices, OrderedRenderCommandQueue queue, int light, Operation<Void> original,
            AbstractClientPlayerEntity player, float delta, float pitch, Hand hand) {
        if (!somevisuals$eligible(player, hand, item)) {
            original.call(renderer, entity, item, display, matrices, queue, light);
            return;
        }
        matrices.push();
        try {
            float scale = ModuleManager.HAND_ANIMATIONS.scale.get();
            matrices.scale(scale, scale, scale);
            original.call(renderer, entity, item, display, matrices, queue, light);
        } finally {
            matrices.pop();
        }
    }

    @Unique
    private static boolean somevisuals$eligible(AbstractClientPlayerEntity player, Hand hand, ItemStack stack) {
        var settings = ModuleManager.HAND_ANIMATIONS;
        return settings.isEnabled() && !player.isUsingItem() && !player.isUsingSpyglass() && !stack.isEmpty() && !stack.isOf(Items.FILLED_MAP)
                && (hand == Hand.MAIN_HAND || settings.offhand.get()) && (!settings.onlySword.get() || stack.isIn(ItemTags.SWORDS));
    }

    @Unique private void somevisuals$resetSwing(Hand hand) {
        somevisuals$swingStart[hand.ordinal()] = Double.NEGATIVE_INFINITY;
        somevisuals$lastSwing[hand.ordinal()] = 0;
    }
}
