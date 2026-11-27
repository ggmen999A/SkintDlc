package com.sixeyes.client.ai;

/**
 * Supervised targets for one tick. The collector emits a sample on tick {@code t + 1}:
 * the features describe tick {@code t} and the motion labels are the rotation change
 * actually performed between {@code t} and {@code t + 1}.
 */
public record NeuroLabels(
        float dyawNext,
        float dpitchNext,
        float click,
        float clickUvX,
        float clickUvY,
        float swingHit
) {
    public static final int SIZE = 6;

    public static final int INDEX_DYAW = 0;
    public static final int INDEX_DPITCH = 1;
    public static final int INDEX_CLICK = 2;
    public static final int INDEX_UV_X = 3;
    public static final int INDEX_UV_Y = 4;
    public static final int INDEX_SWING_HIT = 5;

    public static final String[] NAMES = {
            "dyaw_next", "dpitch_next", "click", "click_uv_x", "click_uv_y", "swing_hit"
    };

    public static NeuroLabels zero() {
        return new NeuroLabels(0f, 0f, 0f, 0f, 0f, 0f);
    }

    public float[] toArray() {
        return new float[]{dyawNext, dpitchNext, click, clickUvX, clickUvY, swingHit};
    }
}
