package com.sixeyes.client.ai;

import com.sixeyes.client.util.rotation.Rotation;
import com.sixeyes.client.util.rotation.RotationUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.Locale;

/**
 * Builds {@link NeuroFeatures} from the live client state. This is the single source of truth
 * for feature extraction: recording and inference both go through this class.
 */
public final class NeuroFeatureEncoder {
    private static final int ATTACK_HISTORY = 32;
    private static final long NO_ATTACK = -1000L;

    private long tick;
    private int targetId = -1;
    private long targetAcquiredTick;
    private int targetAirTicks;
    private int playerAirTicks;
    private float previousTargetYaw;
    private float previousTargetPitch;
    private long lastAttackTick = NO_ATTACK;
    private final long[] attackTicks = new long[ATTACK_HISTORY];
    private int attackIndex;
    private int attackCount;
    private float lastSwingHit;
    private float previousPlayerYaw;
    private float previousPlayerPitch;
    private boolean hasPreviousPlayerRotation;

    public void onTick() {
        tick++;
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null) {
            playerAirTicks = player.onGround() ? 0 : playerAirTicks + 1;
        }
    }

    public long tick() {
        return tick;
    }

    public int targetId() {
        return targetId;
    }

    public void onAttack(LivingEntity target) {
        lastAttackTick = tick;
        attackTicks[attackIndex] = tick;
        attackIndex = (attackIndex + 1) % attackTicks.length;
        if (attackCount < attackTicks.length) {
            attackCount++;
        }
    }

    public void setLastSwingHit(boolean hit) {
        lastSwingHit = hit ? 1f : 0f;
    }

    public void reset() {
        tick = 0L;
        targetId = -1;
        targetAcquiredTick = 0L;
        targetAirTicks = 0;
        playerAirTicks = 0;
        previousTargetYaw = 0f;
        previousTargetPitch = 0f;
        lastAttackTick = NO_ATTACK;
        attackIndex = 0;
        attackCount = 0;
        lastSwingHit = 0f;
        previousPlayerYaw = 0f;
        previousPlayerPitch = 0f;
        hasPreviousPlayerRotation = false;
    }

    public void resetPlayerRotationTracking() {
        hasPreviousPlayerRotation = false;
    }

    public NeuroFeatures encode(LivingEntity target) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            throw new IllegalStateException("encode() called without a local player");
        }
        float yaw = Mth.wrapDegrees(player.getYRot());
        float pitch = Mth.clamp(player.getXRot(), -90f, 90f);
        float previousYaw = hasPreviousPlayerRotation ? previousPlayerYaw : yaw;
        float previousPitch = hasPreviousPlayerRotation ? previousPlayerPitch : pitch;

        NeuroFeatures features = encode(target, yaw, pitch, previousYaw, previousPitch);

        previousPlayerYaw = yaw;
        previousPlayerPitch = pitch;
        hasPreviousPlayerRotation = true;
        return features;
    }

    public NeuroFeatures encode(
            LivingEntity target,
            float yaw,
            float pitch,
            float previousYaw,
            float previousPitch
    ) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) {
            throw new IllegalStateException("encode() called without a local player");
        }

        boolean targetChanged = target.getId() != targetId;
        if (targetChanged) {
            targetId = target.getId();
            targetAcquiredTick = tick;
            targetAirTicks = target.onGround() ? 0 : 1;
            previousTargetYaw = 0f;
            previousTargetPitch = 0f;
        } else {
            targetAirTicks = target.onGround() ? 0 : targetAirTicks + 1;
        }

        float featureYaw = Mth.wrapDegrees(yaw);
        float featurePitch = Mth.clamp(pitch, -90f, 90f);
        float featurePreviousYaw = Mth.wrapDegrees(previousYaw);
        float featurePreviousPitch = Mth.clamp(previousPitch, -90f, 90f);
        float dyaw = Mth.wrapDegrees(featureYaw - featurePreviousYaw);
        float dpitch = featurePitch - featurePreviousPitch;
        float yawRad = (float) Math.toRadians(featureYaw);
        Vec3 forward = new Vec3(-Math.sin(yawRad), 0.0, Math.cos(yawRad));
        Vec3 right = new Vec3(-Math.cos(yawRad), 0.0, -Math.sin(yawRad));

        Vec3 playerVelocity = player.getDeltaMovement();
        float velRight = (float) playerVelocity.dot(right);
        float velForward = (float) playerVelocity.dot(forward);

        float moveForward = player.input != null ? player.input.moveVector.y : 0f;
        float moveStrafe = player.input != null ? player.input.moveVector.x : 0f;

        float pose = player.isCrouching() ? 1f : (player.isSwimming() || player.isFallFlying() ? 2f : 0f);

        ItemStack heldItem = player.getMainHandItem();
        boolean heldMace = false;
        boolean heldTrident = false;
        boolean heldSword = false;
        boolean heldAxe = false;
        if (!heldItem.isEmpty()) {
            heldSword = heldItem.is(ItemTags.SWORDS);
            heldAxe = heldItem.is(ItemTags.AXES);
            heldMace = heldItem.is(Items.MACE);
            heldTrident = heldItem.is(Items.TRIDENT);
        }
        float fallDistance = (float) player.fallDistance;
        boolean maceSmashReady = heldMace
                && !player.onGround()
                && fallDistance > 1.5f
                && !player.hasEffect(MobEffects.SLOW_FALLING);

        NeuroFeatures.Player playerFeatures = new NeuroFeatures.Player(
                featureYaw,
                featurePitch,
                dyaw,
                dpitch,
                player.onGround() ? 1f : 0f,
                player.isSprinting() ? 1f : 0f,
                moveForward,
                moveStrafe,
                velRight,
                velForward,
                (float) playerVelocity.y,
                (float) player.hurtTime,
                playerAirTicks,
                pose,
                heldSword ? 1f : 0f,
                heldAxe ? 1f : 0f,
                heldMace ? 1f : 0f,
                heldTrident ? 1f : 0f,
                fallDistance,
                maceSmashReady ? 1f : 0f,
                player.isBlocking() ? 1f : 0f,
                player.isUsingItem() ? 1f : 0f
        );

        AABB box = target.getBoundingBox();
        Vec3 eye = player.getEyePosition();
        Vec3 center = new Vec3(
                (box.minX + box.maxX) * 0.5,
                (box.minY + box.maxY) * 0.5,
                (box.minZ + box.maxZ) * 0.5
        );
        Vec3 toCenter = center.subtract(eye);
        float relRight = (float) toCenter.dot(right);
        float relForward = (float) toCenter.dot(forward);

        Vec3 closest = new Vec3(
                Mth.clamp(eye.x, box.minX, box.maxX),
                Mth.clamp(eye.y, box.minY, box.maxY),
                Mth.clamp(eye.z, box.minZ, box.maxZ)
        );
        float distance = (float) eye.distanceTo(closest);

        Vec3 targetVelocity = target.getDeltaMovement();
        float bboxWidth = (float) Math.max(box.maxX - box.minX, box.maxZ - box.minZ);
        float bboxHeight = (float) (box.maxY - box.minY);
        boolean shielded = target instanceof Player targetPlayer && targetPlayer.isBlocking();
        NeuroFeatures.Target targetFeatures = new NeuroFeatures.Target(
                distance,
                relRight,
                (float) toCenter.y,
                relForward,
                (float) targetVelocity.dot(right),
                (float) targetVelocity.y,
                (float) targetVelocity.dot(forward),
                bboxHeight,
                bboxWidth,
                target.onGround() ? 1f : 0f,
                targetAirTicks,
                (float) target.hurtTime,
                shielded ? 1f : 0f,
                player.hasLineOfSight(target) ? 1f : 0f
        );

        Rotation look = new Rotation(featureYaw, featurePitch);
        Rotation atCenter = RotationUtil.INSTANCE.getRotationToVec(center, eye);
        float errYaw = Mth.wrapDegrees(atCenter.getYaw() - featureYaw);
        float errPitch = atCenter.getPitch() - featurePitch;
        NeuroAim.AimResult aim = NeuroAim.at(target, eye, look);

        double horizontalDistance = Math.hypot(relRight, relForward);
        double yawHalfAngle = Math.toDegrees(Math.atan2(bboxWidth * 0.5, Math.max(0.05, horizontalDistance)));
        double pitchHalfAngle = Math.toDegrees(Math.atan2(bboxHeight * 0.5, Math.max(0.05, distance + 0.5)));
        float yawEdge = (float) (yawHalfAngle - Math.abs(errYaw));
        float pitchEdge = (float) (pitchHalfAngle - Math.abs(errPitch));

        float angularVelocityYaw = targetChanged
                ? 0f
                : Mth.wrapDegrees(atCenter.getYaw() - previousTargetYaw);
        float angularVelocityPitch = targetChanged
                ? 0f
                : atCenter.getPitch() - previousTargetPitch;
        previousTargetYaw = atCenter.getYaw();
        previousTargetPitch = atCenter.getPitch();

        NeuroFeatures.Aim aimFeatures = new NeuroFeatures.Aim(
                errYaw,
                errPitch,
                yawEdge,
                pitchEdge,
                aim.uvX(),
                aim.uvY(),
                aim.hit() ? 1f : 0f,
                angularVelocityYaw,
                angularVelocityPitch,
                aim.missDistance()
        );

        float ticksSinceAttack = Math.max(0f, Math.min(100f, tick - lastAttackTick));
        NeuroFeatures.Timing timing = new NeuroFeatures.Timing(
                ticksSinceAttack,
                player.getAttackStrengthScale(0.5f),
                Math.max(0f, Math.min(1000f, tick - targetAcquiredTick)),
                countRecentClicks(10),
                (!player.onGround() && player.fallDistance > 0f) ? 1f : 0f,
                lastSwingHit
        );

        return new NeuroFeatures(playerFeatures, targetFeatures, aimFeatures, timing);
    }

    private int countRecentClicks(int window) {
        int count = 0;
        for (int i = 0; i < attackCount; i++) {
            int index = (attackIndex - 1 - i + attackTicks.length) % attackTicks.length;
            if (tick - attackTicks[index] <= window) {
                count++;
            }
        }
        return count;
    }
}
