package com.somevisuals.client.mixin;

import com.somevisuals.client.module.ModuleManager;
import com.somevisuals.client.render.DroppedItemState;
import net.minecraft.client.render.command.OrderedRenderCommandQueue;
import net.minecraft.client.render.entity.EntityRenderer;
import net.minecraft.client.render.entity.EntityRendererFactory;
import net.minecraft.client.render.entity.ItemEntityRenderer;
import net.minecraft.client.render.entity.state.ItemEntityRenderState;
import net.minecraft.client.render.state.CameraRenderState;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.entity.ItemEntity;
import net.minecraft.util.math.RotationAxis;
import net.minecraft.util.math.random.Random;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ItemEntityRenderer.class)
abstract class ItemPhysicsMixin extends EntityRenderer<ItemEntity, ItemEntityRenderState> {
    @Unique private final Random somevisuals$random = Random.create();

    protected ItemPhysicsMixin(EntityRendererFactory.Context context) { super(context); }

    @Inject(method = "createRenderState()Lnet/minecraft/client/render/entity/state/ItemEntityRenderState;", at = @At("HEAD"), cancellable = true)
    private void somevisuals$createState(CallbackInfoReturnable<ItemEntityRenderState> ci) {
        ci.setReturnValue(new DroppedItemState());
    }

    @Inject(method = "updateRenderState(Lnet/minecraft/entity/ItemEntity;Lnet/minecraft/client/render/entity/state/ItemEntityRenderState;F)V", at = @At("RETURN"))
    private void somevisuals$extract(ItemEntity entity, ItemEntityRenderState state, float delta, CallbackInfo ci) {
        if (state instanceof DroppedItemState item) {
            item.grounded = entity.isOnGround();
            item.yaw = Math.floorMod(entity.getId() * 137, 360);
        }
    }

    @Inject(method = "render(Lnet/minecraft/client/render/entity/state/ItemEntityRenderState;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;Lnet/minecraft/client/render/state/CameraRenderState;)V", at = @At("HEAD"), cancellable = true)
    private void somevisuals$render(ItemEntityRenderState state, MatrixStack matrices, OrderedRenderCommandQueue queue,
                                    CameraRenderState camera, CallbackInfo ci) {
        if (!ModuleManager.ITEM_PHYSICS.isEnabled() || !(state instanceof DroppedItemState item) || state.itemRenderState.isEmpty()) return;
        var bounds = state.itemRenderState.getModelBoundingBox();
        matrices.push();
        try {
            float lift = item.grounded ? (float) -bounds.minZ : .1f;
            matrices.translate(0, lift + ModuleManager.ITEM_LIFT.get(), 0);
            matrices.multiply(RotationAxis.POSITIVE_Y.rotationDegrees(item.yaw));
            matrices.multiply(RotationAxis.POSITIVE_X.rotationDegrees(item.grounded ? -90 : state.age * ModuleManager.ITEM_SPIN.get()));
            ItemEntityRenderer.render(matrices, queue, state.light, state, somevisuals$random, bounds);
        } finally {
            matrices.pop();
        }
        super.render(state, matrices, queue, camera);
        ci.cancel();
    }
}
