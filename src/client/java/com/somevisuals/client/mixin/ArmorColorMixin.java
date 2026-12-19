package com.somevisuals.client.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.somevisuals.client.module.ModuleManager;
import com.somevisuals.client.util.Colors;
import net.minecraft.client.model.Model;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.command.ModelCommandRenderer;
import net.minecraft.client.render.command.RenderCommandQueue;
import net.minecraft.client.render.entity.equipment.EquipmentRenderer;
import net.minecraft.client.texture.Sprite;
import net.minecraft.client.util.math.MatrixStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(EquipmentRenderer.class)
abstract class ArmorColorMixin {
    @WrapOperation(method = "render(Lnet/minecraft/client/render/entity/equipment/EquipmentModel$LayerType;Lnet/minecraft/registry/RegistryKey;Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lnet/minecraft/item/ItemStack;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/command/OrderedRenderCommandQueue;ILnet/minecraft/util/Identifier;II)V", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/client/render/command/RenderCommandQueue;submitModel(Lnet/minecraft/client/model/Model;Ljava/lang/Object;Lnet/minecraft/client/util/math/MatrixStack;Lnet/minecraft/client/render/RenderLayer;IIILnet/minecraft/client/texture/Sprite;ILnet/minecraft/client/render/command/ModelCommandRenderer$CrumblingOverlayCommand;)V"))
    private <S> void somevisuals$tint(RenderCommandQueue queue, Model<? super S> model, S state,
            MatrixStack matrices, RenderLayer layer, int light, int overlay, int color, Sprite sprite,
            int outline, ModelCommandRenderer.CrumblingOverlayCommand crumbling, Operation<Void> original) {
        if (layer != RenderLayers.armorEntityGlint() && ModuleManager.ARMOR_COLOR.isEnabled() && sprite == null) {
            float speed = ModuleManager.ARMOR_SPEED.get();
            float blend = speed == 0 ? 0 : (float) (0.5 + 0.5 * Math.sin(System.nanoTime() / 750_000_000.0 * speed));
            int tint = Colors.lerp(ModuleManager.ARMOR_START.get(), ModuleManager.ARMOR_END.get(), blend);
            color = Colors.lerp(color, tint | 0xFF000000, (tint >>> 24) / 255f);
        }
        original.call(queue, model, state, matrices, layer, light, overlay, color, sprite, outline, crumbling);
    }
}
