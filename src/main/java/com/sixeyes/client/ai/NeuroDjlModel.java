package com.sixeyes.client.ai;

import ai.djl.Device;
import ai.djl.Model;
import ai.djl.ndarray.NDArray;
import ai.djl.ndarray.NDList;
import ai.djl.ndarray.NDManager;
import ai.djl.ndarray.types.Shape;
import ai.djl.training.ParameterStore;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;

/** DJL-backed GRU model with a sliding feature window. Model state is kept outside rotation mode instances. */
public final class NeuroDjlModel implements NeuroModel {
    private static final int SEQUENCE = NeuroGruBlock.SEQUENCE;
    private static final int FEATURES = NeuroFeatures.SIZE;

    private Model model;
    private NeuroGruBlock block;
    private NDManager manager;
    private NeuroNormalizer normalizer = NeuroNormalizer.identity();
    private final ArrayDeque<float[]> window = new ArrayDeque<>(SEQUENCE);
    private volatile boolean loaded;
    private volatile String lastLoadError;

    public boolean load(Path directory, String name) {
        lastLoadError = null;
        try {
            NeuroDjL.init();
            close();
            if (!Files.isDirectory(directory)) {
                return false;
            }

            NeuroGruBlock newBlock = new NeuroGruBlock();
            Model newModel = Model.newInstance(name, Device.cpu());
            newModel.setBlock(newBlock);
            newModel.load(directory, name);

            this.block = newBlock;
            this.model = newModel;
            this.manager = newModel.getNDManager();

            Path normalizerFile = directory.resolve(name + ".norm");
            if (Files.exists(normalizerFile)) {
                this.normalizer = NeuroNormalizer.load(normalizerFile);
            } else {
                this.normalizer = NeuroNormalizer.identity();
            }

            window.clear();
            loaded = true;
            return true;
        } catch (Exception e) {
            close();
            lastLoadError = rootCauseMessage(e);
            System.out.println("[Neuro] model load failed: " + lastLoadError);
            return false;
        }
    }

    public String lastLoadError() {
        return lastLoadError;
    }

    @Override
    public boolean isLoaded() {
        return loaded;
    }

    @Override
    public void reset() {
        window.clear();
    }

    @Override
    public NeuroAction predict(float[] features) {
        if (!loaded || block == null || manager == null) {
            return NeuroAction.ZERO;
        }

        float[] modelFeatures = features.clone();
        NeuroFeatures.maskModelInput(modelFeatures);
        float[] normalized = normalizer.normalize(modelFeatures);
        window.addLast(normalized);
        while (window.size() > SEQUENCE) {
            window.removeFirst();
        }
        while (window.size() < SEQUENCE) {
            window.addFirst(normalized);
        }

        float[] flat = new float[SEQUENCE * FEATURES];
        int offset = 0;
        for (float[] row : window) {
            System.arraycopy(row, 0, flat, offset, FEATURES);
            offset += FEATURES;
        }

        try (NDManager sub = manager.newSubManager()) {
            ParameterStore parameterStore = new ParameterStore(sub, false);
            NDArray input = sub.create(flat, new Shape(1, SEQUENCE, FEATURES));
            NDList output = block.forward(parameterStore, new NDList(input), false);
            float[] values = output.singletonOrThrow().toFloatArray();
            int base = (SEQUENCE - 1) * NeuroGruBlock.OUT;

            float dyaw = finite(values[base]);
            float dpitch = finite(values[base + 1]);
            float click = sigmoid(finite(values[base + 2]));
            float uvX = clamp(finite(values[base + 3]), -1f, 1f);
            float uvY = clamp(finite(values[base + 4]), -1f, 1f);
            return new NeuroAction(dyaw, dpitch, click, uvX, uvY);
        } catch (Exception e) {
            loaded = false;
            System.out.println("[Neuro] predict failed: " + e.getMessage());
            return NeuroAction.ZERO;
        }
    }

    @Override
    public void close() {
        loaded = false;
        window.clear();
        if (model != null) {
            model.close();
            model = null;
        }
        block = null;
        manager = null;
    }

    private static float sigmoid(float value) {
        return (float) (1.0 / (1.0 + Math.exp(-value)));
    }

    private static float finite(float value) {
        return Float.isFinite(value) ? value : 0f;
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private static String rootCauseMessage(Throwable throwable) {
        Throwable root = throwable;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        String message = root.getMessage();
        return message != null && !message.isBlank() ? message : root.getClass().getSimpleName();
    }
}
