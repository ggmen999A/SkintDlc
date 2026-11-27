package com.sixeyes.client.ai;

import ai.djl.Device;
import ai.djl.Model;
import ai.djl.ndarray.NDArray;
import ai.djl.ndarray.NDList;
import ai.djl.ndarray.NDManager;
import ai.djl.ndarray.types.LayoutType;
import ai.djl.ndarray.types.Shape;
import ai.djl.training.DefaultTrainingConfig;
import ai.djl.training.GradientCollector;
import ai.djl.training.Trainer;
import ai.djl.training.listener.TrainingListener;
import ai.djl.training.optimizer.AdamW;
import ai.djl.training.tracker.Tracker;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.function.Consumer;
import java.util.stream.Stream;

/**
 * Reads human sessions, fits the normalizer and trains the GRU on a background thread.
 */
public final class NeuroTrainer {
    public static final String MODEL_NAME = "neuro_v2";

    private static final int SEQUENCE = NeuroGruBlock.SEQUENCE;
    private static final int FEATURES = NeuroFeatures.SIZE;
    private static final int LABEL_COUNT = 5;
    private static final int BATCH = 32;
    private static final int WINDOW_STRIDE = 2;
    private static final int MIN_ROWS_WARNING = 2000;
    private static final int COLUMNS = NeuroFeatures.SIZE + NeuroLabels.SIZE + 4;
    private static final int LABEL_START = NeuroFeatures.SIZE;
    private static final int TICK_COLUMN = NeuroFeatures.SIZE + NeuroLabels.SIZE;
    private static final int SEGMENT_COLUMN = TICK_COLUMN + 1;
    private static final int SOURCE_COLUMN = SEGMENT_COLUMN + 2;

    private volatile boolean running;
    private volatile String status = "idle";
    private volatile float lastLoss = Float.NaN;

    public void trainAsync(Path sessionsDir, Path modelDir, int epochs, Consumer<String> reporter) {
        trainAsync(sessionsDir, modelDir, MODEL_NAME, false, epochs, reporter);
    }

    /**
     * Trains or continues a named GRU model.
     *
     * <p>The PvP trainer uses separate model names and model directories per profile. Setting
     * {@code continueTraining} loads the existing weights and normalizer instead of starting fresh.
     */
    public void trainAsync(
            Path sessionsDir,
            Path modelDir,
            String modelName,
            boolean continueTraining,
            int epochs,
            Consumer<String> reporter
    ) {
        if (running) {
            reporter.accept("Neuro: тренировка уже идёт");
            return;
        }
        NeuroDjL.init();
        running = true;
        int actualEpochs = Math.max(1, epochs);

        Thread thread = new Thread(() -> {
            try {
                train(sessionsDir, modelDir, modelName, continueTraining, actualEpochs, reporter);
            } catch (Throwable throwable) {
                throwable.printStackTrace();
                report(reporter, "Neuro: ошибка обучения: " + rootCauseMessage(throwable));
            } finally {
                running = false;
            }
        }, "Neuro-Trainer");
        thread.setDaemon(true);
        thread.start();
    }

    public boolean isRunning() {
        return running;
    }

    public String status() {
        return status;
    }

    public float lastLoss() {
        return lastLoss;
    }

    private void train(
            Path sessionsDir,
            Path modelDir,
            String modelName,
            boolean continueTraining,
            int epochs,
            Consumer<String> reporter
    ) throws IOException {
        if (!Files.isDirectory(sessionsDir)) {
            report(reporter, "Neuro: нет папки сессий " + sessionsDir);
            return;
        }

        Path modelFile = modelDir.resolve(modelName + ".pt");
        Path normalizerFile = modelDir.resolve(modelName + ".norm");
        if (continueTraining && (!Files.exists(modelFile) || !Files.exists(normalizerFile))) {
            report(reporter, "Neuro: нет модели для дообучения в " + modelDir);
            return;
        }

        List<Path> files;
        try (Stream<Path> stream = Files.list(sessionsDir)) {
            files = stream.filter(path -> path.getFileName().toString().endsWith(".csv"))
                    .sorted()
                    .toList();
        }
        if (files.isEmpty()) {
            report(reporter, "Neuro: нет CSV-сессий в " + sessionsDir);
            return;
        }

        List<Row> rows = new ArrayList<>();
        Map<SegmentKey, List<Row>> segments = new LinkedHashMap<>();
        for (Path file : files) {
            readSession(file, rows, segments);
        }

        if (rows.isEmpty()) {
            report(reporter, "Neuro: нет human-сэмплов (source=human)");
            return;
        }

        for (List<Row> segmentRows : segments.values()) {
            segmentRows.sort(Comparator.comparingLong(Row::tick));
            repairRotationFeatures(segmentRows);
        }
        for (Row row : rows) {
            NeuroFeatures.maskModelInput(row.features());
        }

        reportDataWarnings(rows, reporter);

        List<float[]> rawFeatures = new ArrayList<>(rows.size());
        for (Row row : rows) {
            rawFeatures.add(row.features());
        }
        NeuroNormalizer normalizer = continueTraining
                ? NeuroNormalizer.load(normalizerFile)
                : NeuroNormalizer.fit(rawFeatures);

        List<PreparedSegment> preparedSegments = new ArrayList<>();
        List<Window> windows = new ArrayList<>();
        for (List<Row> segmentRows : segments.values()) {
            segmentRows.sort(Comparator.comparingLong(Row::tick));
            if (segmentRows.size() < SEQUENCE) {
                continue;
            }

            float[][] features = new float[segmentRows.size()][];
            float[][] labels = new float[segmentRows.size()][];
            for (int i = 0; i < segmentRows.size(); i++) {
                Row row = segmentRows.get(i);
                features[i] = normalizer.normalize(row.features());
                labels[i] = row.labels();
            }

            PreparedSegment prepared = new PreparedSegment(features, labels);
            preparedSegments.add(prepared);
            for (int start = 0; start + SEQUENCE <= features.length; start += WINDOW_STRIDE) {
                windows.add(new Window(prepared, start));
            }
        }

        if (windows.isEmpty()) {
            report(reporter, "Neuro: слишком мало данных для окна " + SEQUENCE + " тиков");
            return;
        }

        report(reporter, String.format(Locale.US,
                "Neuro: сессий=%d, строк=%d, сегментов=%d, окон=%d, эпох=%d",
                files.size(), rows.size(), preparedSegments.size(), windows.size(), epochs));

        Shape inputShape = new Shape(
                new long[]{BATCH, SEQUENCE, FEATURES},
                new LayoutType[]{LayoutType.BATCH, LayoutType.TIME, LayoutType.CHANNEL}
        );

        try (NDManager batchManager = NDManager.newBaseManager(Device.cpu());
             Model model = Model.newInstance(modelName, Device.cpu())) {

            NeuroGruBlock block = new NeuroGruBlock();
            model.setBlock(block);
            if (continueTraining) {
                try {
                    model.load(modelDir, modelName);
                } catch (Exception exception) {
                    report(reporter, "Neuro: ошибка загрузки модели для дообучения: " + exception.getMessage());
                    return;
                }
            }
            NeuroLoss loss = new NeuroLoss();

            DefaultTrainingConfig config = new DefaultTrainingConfig(loss)
                    .optOptimizer(AdamW.adam()
                            .optLearningRateTracker(Tracker.fixed(1.0e-3f))
                            .optClipGrad(1.0f)
                            .optWeightDecays(1.0e-5f)
                            .build())
                    .addTrainingListeners(TrainingListener.Defaults.basic());

            try (Trainer trainer = model.newTrainer(config)) {
                trainer.initialize(inputShape);
                Random random = new Random(1337L);

                for (int epoch = 0; epoch < epochs; epoch++) {
                    Collections.shuffle(windows, random);
                    double epochLoss = 0.0;
                    int batches = 0;

                    for (int start = 0; start < windows.size(); start += BATCH) {
                        int count = Math.min(BATCH, windows.size() - start);
                        float[] input = new float[count * SEQUENCE * FEATURES];
                        float[] target = new float[count * SEQUENCE * LABEL_COUNT];
                        fillBatch(windows, start, count, input, target);

                        NDArray x = batchManager.create(input, new Shape(count, SEQUENCE, FEATURES));
                        NDArray y = batchManager.create(target, new Shape((long) count * SEQUENCE, LABEL_COUNT));

                        NDList prediction;
                        NDArray batchLoss;
                        try (GradientCollector collector = trainer.newGradientCollector()) {
                            prediction = trainer.forward(new NDList(x));
                            batchLoss = loss.evaluate(new NDList(y), prediction);
                            collector.backward(batchLoss);
                            epochLoss += batchLoss.toFloatArray()[0];
                        }
                        trainer.step();

                        prediction.close();
                        batchLoss.close();
                        x.close();
                        y.close();
                        batches++;
                    }

                    lastLoss = (float) (epochLoss / Math.max(1, batches));
                    status = "epoch " + (epoch + 1) + "/" + epochs
                            + " loss=" + String.format(Locale.US, "%.6f", lastLoss);
                    report(reporter, "Neuro: " + status);
                }
            }

            Files.createDirectories(modelDir);
            model.save(modelDir, modelName);
            normalizer.save(normalizerFile);
            report(reporter, "Neuro: модель сохранена в " + modelDir);
        }
    }

    private static void repairRotationFeatures(List<Row> rows) {
        for (int i = 0; i < rows.size(); i++) {
            float[] features = rows.get(i).features();
            features[NeuroFeatures.INDEX_PLAYER_YAW] =
                    wrapDegrees(features[NeuroFeatures.INDEX_PLAYER_YAW]);
            features[NeuroFeatures.INDEX_PLAYER_PITCH] =
                    clamp(features[NeuroFeatures.INDEX_PLAYER_PITCH], -90f, 90f);

            if (i == 0) {
                features[NeuroFeatures.INDEX_PLAYER_DYAW] = 0f;
                features[NeuroFeatures.INDEX_PLAYER_DPITCH] = 0f;
            } else {
                float[] previous = rows.get(i - 1).features();
                features[NeuroFeatures.INDEX_PLAYER_DYAW] = wrapDegrees(
                        features[NeuroFeatures.INDEX_PLAYER_YAW]
                                - previous[NeuroFeatures.INDEX_PLAYER_YAW]
                );
                features[NeuroFeatures.INDEX_PLAYER_DPITCH] =
                        features[NeuroFeatures.INDEX_PLAYER_PITCH]
                                - previous[NeuroFeatures.INDEX_PLAYER_PITCH];
            }
        }
    }

    private static float wrapDegrees(float value) {
        float wrapped = value % 360f;
        if (wrapped >= 180f) {
            wrapped -= 360f;
        } else if (wrapped < -180f) {
            wrapped += 360f;
        }
        return wrapped;
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private void reportDataWarnings(List<Row> rows, Consumer<String> reporter) {
        if (rows.size() < MIN_ROWS_WARNING) {
            report(reporter, "Neuro: предупреждение — мало данных (" + rows.size()
                    + " строк); для PvP нужно хотя бы несколько тысяч");
        }

        int weaponRows = 0;
        int clicks = 0;
        int misses = 0;
        boolean sawPlayerSizedTarget = false;
        for (Row row : rows) {
            float[] features = row.features();
            if (features[NeuroFeatures.INDEX_HELD_SWORD] > 0
                    || features[NeuroFeatures.INDEX_HELD_AXE] > 0
                    || features[NeuroFeatures.INDEX_HELD_MACE] > 0
                    || features[NeuroFeatures.INDEX_HELD_TRIDENT] > 0) {
                weaponRows++;
            }
            if (features[NeuroFeatures.INDEX_TARGET_BBOX_HEIGHT] > 1.4f) {
                sawPlayerSizedTarget = true;
            }
            if (row.labels()[NeuroLabels.INDEX_CLICK] > 0) {
                clicks++;
                if (row.swingHit() <= 0) {
                    misses++;
                }
            }
        }

        if (weaponRows == 0) {
            report(reporter, "Neuro: в датасете нет оружия в руке; для меча/булавы запиши с оружием");
        }
        if (!sawPlayerSizedTarget) {
            report(reporter, "Neuro: цели не похожи на игроков; для PvP запиши против игроков");
        }
        if (clicks == 0) {
            report(reporter, "Neuro: в датасете нет кликов; click/intent головы не обучатся");
        } else if (misses == 0) {
            report(reporter, "Neuro: в датасете нет промахов (все клики попали); модель не увидит ошибок");
        }
    }

    private void readSession(Path file, List<Row> rows, Map<SegmentKey, List<Row>> segments)
            throws IOException {
        Map<Integer, List<Row>> bySegment = new HashMap<>();
        List<String> lines = Files.readAllLines(file, StandardCharsets.UTF_8);

        for (String line : lines) {
            if (line.isBlank() || line.startsWith("#") || line.startsWith("player_yaw,")) {
                continue;
            }
            String[] parts = line.split(",", -1);
            if (parts.length < COLUMNS) {
                continue;
            }
            if (!"human".equals(parts[SOURCE_COLUMN])) {
                continue;
            }

            float[] features = new float[FEATURES];
            for (int i = 0; i < FEATURES; i++) {
                features[i] = parseFloat(parts[i]);
            }

            float[] labels = new float[LABEL_COUNT];
            for (int i = 0; i < LABEL_COUNT; i++) {
                labels[i] = parseFloat(parts[LABEL_START + i]);
            }

            long tick = parseLong(parts[TICK_COLUMN]);
            int segmentId = parseInt(parts[SEGMENT_COLUMN]);
            float swingHit = parseFloat(parts[LABEL_START + NeuroLabels.INDEX_SWING_HIT]);
            Row row = new Row(features, labels, tick, swingHit);
            rows.add(row);
            bySegment.computeIfAbsent(segmentId, ignored -> new ArrayList<>()).add(row);
        }

        String fileName = file.getFileName().toString();
        for (Map.Entry<Integer, List<Row>> entry : bySegment.entrySet()) {
            segments.put(new SegmentKey(fileName, entry.getKey()), entry.getValue());
        }
    }

    private static void fillBatch(
            List<Window> windows,
            int start,
            int count,
            float[] input,
            float[] target
    ) {
        int inputOffset = 0;
        int targetOffset = 0;
        for (int b = 0; b < count; b++) {
            Window window = windows.get(start + b);
            for (int t = 0; t < SEQUENCE; t++) {
                System.arraycopy(
                        window.segment().features()[window.start() + t],
                        0,
                        input,
                        inputOffset,
                        FEATURES
                );
                inputOffset += FEATURES;
                System.arraycopy(
                        window.segment().labels()[window.start() + t],
                        0,
                        target,
                        targetOffset,
                        LABEL_COUNT
                );
                targetOffset += LABEL_COUNT;
            }
        }
    }

    private void report(Consumer<String> reporter, String message) {
        status = message;
        reporter.accept(message);
    }

    private static float parseFloat(String value) {
        try {
            return Float.parseFloat(value);
        } catch (NumberFormatException e) {
            return 0f;
        }
    }

    private static int parseInt(String value) {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static long parseLong(String value) {
        try {
            return Long.parseLong(value);
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    private static String rootCauseMessage(Throwable throwable) {
        Throwable root = throwable;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        String message = root.getMessage();
        return message != null && !message.isBlank() ? message : root.getClass().getSimpleName();
    }

    private record Row(float[] features, float[] labels, long tick, float swingHit) {
    }

    private record SegmentKey(String file, int segmentId) {
    }

    private record PreparedSegment(float[][] features, float[][] labels) {
    }

    private record Window(PreparedSegment segment, int start) {
    }
}
