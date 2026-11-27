package com.sixeyes.client.ai;

import com.sixeyes.client.util.rotation.Rotation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;

/** Hitbox-relative geometry shared by the collector and the runtime. */
public final class NeuroAim {
    public static final double HITBOX_EXPAND = 0.1;
    public static final float MAX_REACH = 6.0f;

    private NeuroAim() {
    }

    public record AimResult(float uvX, float uvY, boolean hit, float missDistance) {
    }

    public static AimResult at(LivingEntity target, Vec3 eye, Rotation look) {
        AABB box = target.getBoundingBox().inflate(HITBOX_EXPAND);
        double width = box.maxX - box.minX;
        double height = box.maxY - box.minY;
        if (width <= 1.0e-6 || height <= 1.0e-6) {
            return new AimResult(0f, 0f, false, 1f);
        }

        Vec3 direction = look.toDirectionVec();
        Vec3 end = eye.add(direction.scale(MAX_REACH));
        Optional<Vec3> hit = box.clip(eye, end);

        if (hit.isPresent()) {
            Vec3 point = hit.get();
            float u = (float) ((point.x - box.minX) / width);
            float v = (float) ((point.y - box.minY) / height);
            return new AimResult(
                    Mth.clamp(u * 2f - 1f, -1f, 1f),
                    Mth.clamp(v * 2f - 1f, -1f, 1f),
                    true,
                    0f
            );
        }

        Vec3 center = box.getCenter();
        Vec3 offset = center.subtract(eye);
        double projection = Math.max(0.0, offset.dot(direction));
        double miss = offset.subtract(direction.scale(projection)).length();
        return new AimResult(0f, 0f, false, (float) miss);
    }
}
