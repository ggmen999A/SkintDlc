package com.sixeyes.client.ai;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Feature mean/std stored next to the model so recording and inference use the same scale. */
public final class NeuroNormalizer {
    private static final float MIN_STD = 1.0e-3f;

    private final float[] mean;
    private final float[] std;

    public NeuroNormalizer(float[] mean, float[] std) {
        if (mean.length != NeuroFeatures.SIZE || std.length != NeuroFeatures.SIZE) {
            throw new IllegalArgumentException("Normalizer size mismatch");
        }
        this.mean = mean;
        this.std = std;
    }

    public static NeuroNormalizer identity() {
        float[] mean = new float[NeuroFeatures.SIZE];
        float[] std = new float[NeuroFeatures.SIZE];
        java.util.Arrays.fill(std, 1f);
        return new NeuroNormalizer(mean, std);
    }

    public static NeuroNormalizer fit(List<float[]> rows) {
        int size = NeuroFeatures.SIZE;
        float[] sum = new float[size];
        float[] sumSquares = new float[size];

        for (float[] row : rows) {
            for (int i = 0; i < size; i++) {
                float value = row[i];
                sum[i] += value;
                sumSquares[i] += value * value;
            }
        }

        int count = Math.max(1, rows.size());
        float[] mean = new float[size];
        float[] std = new float[size];
        for (int i = 0; i < size; i++) {
            mean[i] = sum[i] / count;
            float variance = sumSquares[i] / count - mean[i] * mean[i];
            std[i] = (float) Math.sqrt(Math.max(variance, 1.0e-8));
            if (std[i] < MIN_STD) {
                std[i] = 1f;
            }
        }
        return new NeuroNormalizer(mean, std);
    }

    public float[] normalize(float[] features) {
        float[] normalized = new float[features.length];
        for (int i = 0; i < features.length; i++) {
            float value = (features[i] - mean[i]) / std[i];
            normalized[i] = Float.isFinite(value) ? value : 0f;
        }
        return normalized;
    }

    public void save(Path file) throws IOException {
        Files.createDirectories(file.getParent());
        StringBuilder meanLine = new StringBuilder();
        StringBuilder stdLine = new StringBuilder();
        for (int i = 0; i < mean.length; i++) {
            if (i > 0) {
                meanLine.append(',');
                stdLine.append(',');
            }
            meanLine.append(mean[i]);
            stdLine.append(std[i]);
        }
        Files.writeString(file, meanLine + "\n" + stdLine + "\n", StandardCharsets.UTF_8);
    }

    public static NeuroNormalizer load(Path file) throws IOException {
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);
        if (lines.size() < 2) {
            throw new IOException("Malformed normalizer: " + file);
        }
        float[] mean = parse(lines.get(0));
        float[] std = parse(lines.get(1));
        return new NeuroNormalizer(mean, std);
    }

    private static float[] parse(String line) throws IOException {
        String[] parts = line.split(",", -1);
        if (parts.length != NeuroFeatures.SIZE) {
            throw new IOException("Malformed normalizer row: " + parts.length + " values");
        }
        float[] values = new float[parts.length];
        for (int i = 0; i < parts.length; i++) {
            values[i] = Float.parseFloat(parts[i]);
        }
        return values;
    }
}
