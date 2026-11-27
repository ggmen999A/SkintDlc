package com.sixeyes.client.ai;

/** Inference contract used by the rotation layer. */
public interface NeuroModel extends AutoCloseable {

    boolean isLoaded();

    /** Clears the sequence window. Call on target change, respawn and teleport. */
    void reset();

    /** One control tick. Returns per-tick deltas and auxiliary heads in degrees/probabilities. */
    NeuroAction predict(float[] features);

    @Override
    void close();

    record NeuroAction(float dyaw, float dpitch, float clickProbability, float uvX, float uvY) {
        public static final NeuroAction ZERO = new NeuroAction(0f, 0f, 0f, 0f, 0f);
    }
}
