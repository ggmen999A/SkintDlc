package com.sixeyes.client.ai;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Human-readable technical trace of the PvP trainer's decisions.
 *
 * <p>The file contains observable inputs, model output and module actions. It is not a dump of
 * hidden model state or chain-of-thought.
 */
public final class PvpTrainerLogger implements AutoCloseable {
    public static final String LOG_DIR = "sixeyes/ai/logs";
    private static final DateTimeFormatter FILE_TIME = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss_SSS");
    private static final int QUEUE_CAPACITY = 4096;
    private static final int FLUSH_EVERY = 20;

    public enum Detail {
        COMPACT,
        DETAILED
    }

    public record Decision(
            long tick,
            String profile,
            String scenario,
            float[] features,
            NeuroModel.NeuroAction prediction,
            String action,
            String result,
            String reason
    ) {
    }

    private final Path file;
    private final String profile;
    private final String scenario;
    private final Detail detail;
    private final BufferedWriter writer;
    private final BlockingQueue<String> queue = new LinkedBlockingQueue<>(QUEUE_CAPACITY);
    private final Thread worker;
    private volatile boolean running = true;
    private long events;

    private PvpTrainerLogger(
            Path file,
            String profile,
            String scenario,
            Detail detail,
            BufferedWriter writer
    ) {
        this.file = file;
        this.profile = profile;
        this.scenario = scenario;
        this.detail = detail;
        this.writer = writer;
        this.worker = new Thread(this::run, "PvpTrainer-Logger");
        this.worker.setDaemon(true);
        this.worker.start();
    }

    public static PvpTrainerLogger open(
            Path directory,
            String profile,
            String scenario,
            Detail detail
    ) throws IOException {
        return open(directory, profile, scenario, detail, true);
    }

    public static PvpTrainerLogger open(
            Path directory,
            String profile,
            String scenario,
            Detail detail,
            boolean newFilePerSession
    ) throws IOException {
        Files.createDirectories(directory);
        String sessionId = LocalDateTime.now().format(FILE_TIME);
        String fileName = newFilePerSession
                ? sessionId + "_" + sanitize(profile) + "_" + sanitize(scenario) + ".txt"
                : sanitize(profile) + "_" + sanitize(scenario) + ".txt";
        Path file = directory.resolve(fileName);
        BufferedWriter writer = Files.newBufferedWriter(
                file,
                StandardCharsets.UTF_8,
                StandardOpenOption.CREATE,
                newFilePerSession ? StandardOpenOption.TRUNCATE_EXISTING : StandardOpenOption.APPEND,
                StandardOpenOption.WRITE
        );
        writer.write("PvpTrainer technical decision trace");
        writer.newLine();
        writer.write("# session_id=" + sessionId);
        writer.newLine();
        writer.write("# profile=" + profile);
        writer.newLine();
        writer.write("# scenario=" + scenario);
        writer.newLine();
        writer.write("# detail=" + detail);
        writer.newLine();
        writer.write("# started=" + LocalDateTime.now());
        writer.newLine();
        writer.write("# file_mode=" + (newFilePerSession ? "new-file-per-session" : "append"));
        writer.newLine();
        writer.write("# columns=timestamp,tick,event,profile,scenario,prediction,action,result,details");
        writer.newLine();
        writer.flush();
        return new PvpTrainerLogger(file, profile, scenario, detail, writer);
    }

    public void decision(Decision decision) {
        String predictionText = decision.prediction() == null
                ? "none"
                : String.format(Locale.US,
                "dyaw=%.2f,dpitch=%.2f,click=%.3f,uv_x=%.2f,uv_y=%.2f",
                decision.prediction().dyaw(),
                decision.prediction().dpitch(),
                decision.prediction().clickProbability(),
                decision.prediction().uvX(),
                decision.prediction().uvY());
        write("DECISION", decision.tick(), predictionText, decision.action(), decision.result(),
                describeFeatures(decision.features()));
    }

    public void event(String name, long tick, String message) {
        write(name, tick, "-", "-", "-", message);
    }

    public void error(String operation, long tick, String message) {
        write("ERROR", tick, "-", "-", "-", operation + ": " + message);
    }

    public Path file() {
        return file;
    }

    public long events() {
        return events;
    }

    @Override
    public void close() {
        running = false;
        worker.interrupt();
        try {
            worker.join(3000L);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        try {
            writer.close();
        } catch (IOException ignored) {
        }
    }

    private void write(
            String event,
            long tick,
            String prediction,
            String action,
            String result,
            String details
    ) {
        String line = LocalDateTime.now()
                + "," + tick
                + "," + escape(event)
                + "," + escape(profile)
                + "," + escape(scenario)
                + "," + escape(prediction)
                + "," + escape(action)
                + "," + escape(result)
                + "," + escape(details);
        events++;
        queue.offer(line);
    }

    private String describeFeatures(float[] values) {
        if (values == null || values.length == 0) {
            return "features=none";
        }
        if (detail == Detail.DETAILED) {
            StringBuilder sb = new StringBuilder("features=");
            for (int i = 0; i < values.length; i++) {
                if (i > 0) {
                    sb.append(';');
                }
                String name = i < NeuroFeatures.NAMES.length ? NeuroFeatures.NAMES[i] : "feature_" + i;
                sb.append(name).append('=').append(format(values[i]));
            }
            return sb.toString();
        }

        List<String> selected = new ArrayList<>(6);
        addFeature(selected, values, "target_dist_hitbox");
        addFeature(selected, values, "aim_err_yaw_center");
        addFeature(selected, values, "aim_err_pitch_center");
        addFeature(selected, values, "player_held_sword");
        addFeature(selected, values, "target_on_ground");
        addFeature(selected, values, "timing_attack_cooldown");
        return "features=" + String.join(";", selected);
    }

    private static void addFeature(List<String> output, float[] values, String name) {
        for (int i = 0; i < NeuroFeatures.NAMES.length; i++) {
            if (NeuroFeatures.NAMES[i].equals(name) && i < values.length) {
                output.add(name + "=" + format(values[i]));
                return;
            }
        }
    }

    private static String format(float value) {
        return String.format(Locale.US, "%.3f", value);
    }

    private static String escape(String value) {
        if (value == null) {
            return "";
        }
        return value.replace('\n', ' ').replace('\r', ' ').replace(',', ' ');
    }

    private static String sanitize(String value) {
        return value == null ? "unknown" : value.replaceAll("[^a-zA-Z0-9._-]", "_");
    }

    private void run() {
        int sinceFlush = 0;
        try {
            while (running || !queue.isEmpty()) {
                String line;
                try {
                    line = queue.poll(200L, TimeUnit.MILLISECONDS);
                } catch (InterruptedException e) {
                    if (!running && queue.isEmpty()) {
                        break;
                    }
                    continue;
                }
                if (line == null) {
                    continue;
                }
                writer.write(line);
                writer.newLine();
                if (++sinceFlush >= FLUSH_EVERY) {
                    writer.flush();
                    sinceFlush = 0;
                }
            }
        } catch (IOException e) {
            System.out.println("[PvpTrainer] log write failed: " + e.getMessage());
        } finally {
            try {
                writer.flush();
            } catch (IOException ignored) {
            }
        }
    }
}
