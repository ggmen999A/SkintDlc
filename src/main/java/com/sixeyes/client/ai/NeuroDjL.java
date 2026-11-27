package com.sixeyes.client.ai;

import net.minecraft.client.Minecraft;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.stream.Stream;

/** One-time DJL configuration. Must run before the PyTorch engine is initialized. */
public final class NeuroDjL {
    private static boolean initialized;

    private NeuroDjL() {
    }

    public static synchronized void init() {
        if (initialized) {
            return;
        }
        initialized = true;

        if (System.getProperty("DJL_CACHE_DIR") == null) {
            File cacheDir = new File(Minecraft.getInstance().gameDirectory, "sixeyes/djl");
            if (!cacheDir.exists()) {
                cacheDir.mkdirs();
            }

            // Sync from user home cache (~/.djl.ai) if available and local is missing binaries
            File userHomeDjl = new File(System.getProperty("user.home"), ".djl.ai/pytorch");
            File localDjl = new File(cacheDir, "pytorch");
            if (userHomeDjl.isDirectory()) {
                syncDjlCache(userHomeDjl.toPath(), localDjl.toPath());
            }

            System.setProperty("DJL_CACHE_DIR", cacheDir.getAbsolutePath());
        }
        // Do not force DJL offline here. The PyTorch engine needs to download its native
        // CPU runtime on first use unless that runtime is already present in the cache.
        if (System.getProperty("ai.djl.pytorch.num_threads") == null) {
            System.setProperty("ai.djl.pytorch.num_threads", "2");
        }
        if (System.getProperty("ai.djl.pytorch.num_interop_threads") == null) {
            System.setProperty("ai.djl.pytorch.num_interop_threads", "1");
        }
    }

    private static void syncDjlCache(Path source, Path target) {
        try {
            if (!Files.exists(target)) {
                Files.createDirectories(target);
            }
            try (Stream<Path> stream = Files.walk(source)) {
                stream.forEach(srcPath -> {
                    try {
                        Path rel = source.relativize(srcPath);
                        Path dest = target.resolve(rel);
                        if (Files.isDirectory(srcPath)) {
                            if (!Files.exists(dest)) {
                                Files.createDirectories(dest);
                            }
                        } else if (!Files.exists(dest) || Files.size(dest) == 0) {
                            Files.copy(srcPath, dest, StandardCopyOption.REPLACE_EXISTING);
                        }
                    } catch (IOException ignored) {
                    }
                });
            }
        } catch (Exception ignored) {
        }
    }
}

