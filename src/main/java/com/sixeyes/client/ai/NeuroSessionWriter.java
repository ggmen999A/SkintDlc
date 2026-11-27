package com.sixeyes.client.ai;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Appends rows to a single session file on a daemon thread.
 */
public final class NeuroSessionWriter implements AutoCloseable {
    private static final int QUEUE_CAPACITY = 8192;
    private static final int FLUSH_EVERY = 40;

    private final Path file;
    private final BufferedWriter writer;
    private final BlockingQueue<String> queue = new LinkedBlockingQueue<>(QUEUE_CAPACITY);
    private final AtomicLong dropped = new AtomicLong();
    private final Thread worker;
    private volatile boolean running = true;

    private NeuroSessionWriter(Path file, BufferedWriter writer) {
        this.file = file;
        this.writer = writer;
        this.worker = new Thread(this::run, "Neuro-Writer");
        this.worker.setDaemon(true);
        this.worker.start();
    }

    public static NeuroSessionWriter open(Path directory, String sessionId, String metadata) throws IOException {
        Files.createDirectories(directory);
        Path file = directory.resolve(sessionId + ".csv");
        BufferedWriter writer = Files.newBufferedWriter(
                file,
                StandardCharsets.UTF_8,
                StandardOpenOption.CREATE,
                StandardOpenOption.TRUNCATE_EXISTING,
                StandardOpenOption.WRITE
        );
        writer.write("# " + metadata);
        writer.newLine();
        writer.write(NeuroSample.HEADER);
        writer.newLine();
        writer.flush();
        return new NeuroSessionWriter(file, writer);
    }

    public void write(NeuroSample sample) {
        if (!running) {
            return;
        }
        if (!queue.offer(sample.toCsv())) {
            dropped.incrementAndGet();
        }
    }

    public Path file() {
        return file;
    }

    public long dropped() {
        return dropped.get();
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

    private void run() {
        int sinceFlush = 0;
        try {
            while (running || !queue.isEmpty()) {
                String line;
                try {
                    line = queue.poll(200L, java.util.concurrent.TimeUnit.MILLISECONDS);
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
            e.printStackTrace();
        } finally {
            try {
                writer.flush();
            } catch (IOException ignored) {
            }
        }
    }
}
