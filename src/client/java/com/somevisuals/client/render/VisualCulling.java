package com.somevisuals.client.render;

import com.somevisuals.client.module.ModuleManager;
import net.minecraft.client.render.Frustum;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.entity.Entity;
import net.minecraft.util.math.Box;

public final class VisualCulling {
    private static Frustum frustum;

    private VisualCulling() {}

    public static void setFrustum(Frustum current) { frustum = current; }

    static boolean outside(Box bounds) {
        return ModuleManager.OPTIMIZATION.isEnabled() && frustum != null && !frustum.isVisible(bounds);
    }

    static Iterable<Entity> nearby(ClientWorld world, Entity player, double radius) {
        if (!ModuleManager.OPTIMIZATION.isEnabled()) return world.getEntities();
        return world.getOtherEntities(player, player.getBoundingBox().expand(radius + 1));
    }
}
