package com.sixeyes.client.ai;

/**
 * Per-tick state snapshot for Neuro v2.
 *
 * <p>All values are in the player's local frame or in hitbox-relative units. The order of
 * {@link #NAMES} must match {@link #toArray()} and the CSV header written by
 * {@link NeuroSample#HEADER}.
 */
public record NeuroFeatures(Player player, Target target, Aim aim, Timing timing) {

    public static final int SIZE = 52;

    public static final int INDEX_PLAYER_YAW = 0;
    public static final int INDEX_PLAYER_PITCH = 1;
    public static final int INDEX_PLAYER_DYAW = 2;
    public static final int INDEX_PLAYER_DPITCH = 3;
    public static final int INDEX_HELD_SWORD = 14;
    public static final int INDEX_HELD_AXE = 15;
    public static final int INDEX_HELD_MACE = 16;
    public static final int INDEX_HELD_TRIDENT = 17;
    public static final int INDEX_TARGET_BBOX_HEIGHT = 29;
    public static final int INDEX_TARGET_BBOX_WIDTH = 30;

    public static final String[] NAMES = {
            "player_yaw", "player_pitch", "player_dyaw", "player_dpitch",
            "player_on_ground", "player_sprinting", "player_move_forward", "player_move_strafe",
            "player_vel_right", "player_vel_forward", "player_vel_y", "player_hurt_time",
            "player_air_ticks", "player_pose",
            "player_held_sword", "player_held_axe", "player_held_mace", "player_held_trident",
            "player_fall_distance", "player_mace_smash_ready", "player_blocking", "player_using_item",
            "target_dist_hitbox", "target_rel_right", "target_rel_up", "target_rel_forward",
            "target_vel_right", "target_vel_up", "target_vel_forward",
            "target_bbox_height", "target_bbox_width", "target_on_ground",
            "target_air_ticks", "target_hurt_time", "target_shielded", "target_los",
            "aim_err_yaw_center", "aim_err_pitch_center", "aim_err_yaw_edge", "aim_err_pitch_edge",
            "aim_uv_x", "aim_uv_y", "aim_ray_hit", "target_ang_vel_yaw", "target_ang_vel_pitch",
            "aim_ray_miss_dist",
            "timing_ticks_since_attack", "timing_attack_cooldown", "timing_ticks_since_target",
            "timing_recent_clicks", "timing_crit_ready", "timing_last_swing_hit"
    };

    static {
        if (NAMES.length != SIZE) {
            throw new IllegalStateException("Neuro feature name count mismatch: " + NAMES.length);
        }
    }

    public float[] toArray() {
        float[] out = new float[SIZE];
        int index = 0;
        index = player.write(out, index);
        index = target.write(out, index);
        index = aim.write(out, index);
        timing.write(out, index);
        return out;
    }

    /**
     * Absolute yaw/pitch are kept in the CSV for diagnostics but are not fed to the model:
     * the same aim behaviour must work at any world direction, and local hitbox features
     * already describe the geometry.
     */
    public static void maskModelInput(float[] values) {
        values[INDEX_PLAYER_YAW] = 0f;
        values[INDEX_PLAYER_PITCH] = 0f;
    }

    public float[] toModelArray() {
        float[] values = toArray();
        maskModelInput(values);
        return values;
    }

    public record Player(
            float yaw,
            float pitch,
            float dyaw,
            float dpitch,
            float onGround,
            float sprinting,
            float moveForward,
            float moveStrafe,
            float velRight,
            float velForward,
            float velY,
            float hurtTime,
            float airTicks,
            float pose,
            float heldSword,
            float heldAxe,
            float heldMace,
            float heldTrident,
            float fallDistance,
            float maceSmashReady,
            float blocking,
            float usingItem
    ) {
        public static final int SIZE = 22;

        public int write(float[] out, int index) {
            out[index++] = yaw;
            out[index++] = pitch;
            out[index++] = dyaw;
            out[index++] = dpitch;
            out[index++] = onGround;
            out[index++] = sprinting;
            out[index++] = moveForward;
            out[index++] = moveStrafe;
            out[index++] = velRight;
            out[index++] = velForward;
            out[index++] = velY;
            out[index++] = hurtTime;
            out[index++] = airTicks;
            out[index++] = pose;
            out[index++] = heldSword;
            out[index++] = heldAxe;
            out[index++] = heldMace;
            out[index++] = heldTrident;
            out[index++] = fallDistance;
            out[index++] = maceSmashReady;
            out[index++] = blocking;
            out[index++] = usingItem;
            return index;
        }
    }

    public record Target(
            float distHitbox,
            float relRight,
            float relUp,
            float relForward,
            float velRight,
            float velUp,
            float velForward,
            float bboxHeight,
            float bboxWidth,
            float onGround,
            float airTicks,
            float hurtTime,
            float shielded,
            float los
    ) {
        public static final int SIZE = 14;

        public int write(float[] out, int index) {
            out[index++] = distHitbox;
            out[index++] = relRight;
            out[index++] = relUp;
            out[index++] = relForward;
            out[index++] = velRight;
            out[index++] = velUp;
            out[index++] = velForward;
            out[index++] = bboxHeight;
            out[index++] = bboxWidth;
            out[index++] = onGround;
            out[index++] = airTicks;
            out[index++] = hurtTime;
            out[index++] = shielded;
            out[index++] = los;
            return index;
        }
    }

    public record Aim(
            float errYawCenter,
            float errPitchCenter,
            float errYawEdge,
            float errPitchEdge,
            float uvX,
            float uvY,
            float rayHit,
            float targetAngVelYaw,
            float targetAngVelPitch,
            float rayMissDistance
    ) {
        public static final int SIZE = 10;

        public int write(float[] out, int index) {
            out[index++] = errYawCenter;
            out[index++] = errPitchCenter;
            out[index++] = errYawEdge;
            out[index++] = errPitchEdge;
            out[index++] = uvX;
            out[index++] = uvY;
            out[index++] = rayHit;
            out[index++] = targetAngVelYaw;
            out[index++] = targetAngVelPitch;
            out[index++] = rayMissDistance;
            return index;
        }
    }

    public record Timing(
            float ticksSinceAttack,
            float attackCooldown,
            float ticksSinceTarget,
            float recentClicks,
            float critReady,
            float lastSwingHit
    ) {
        public static final int SIZE = 6;

        public int write(float[] out, int index) {
            out[index++] = ticksSinceAttack;
            out[index++] = attackCooldown;
            out[index++] = ticksSinceTarget;
            out[index++] = recentClicks;
            out[index++] = critReady;
            out[index++] = lastSwingHit;
            return index;
        }
    }
}
