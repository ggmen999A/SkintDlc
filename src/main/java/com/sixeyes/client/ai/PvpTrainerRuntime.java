package com.sixeyes.client.ai;

import com.sixeyes.client.util.rotation.Rotation;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;

/**
 * Profile-local inference runtime for the PvP trainer.
 *
 * <p>Unlike {@link NeuroRuntime}, this class is not a singleton: every PvP profile can own one
 * runtime with its own model, normalizer and sliding sequence window.
 */
public final class PvpTrainerRuntime {
    private final NeuroFeatureEncoder encoder = new NeuroFeatureEncoder();

    private volatile NeuroDjlModel model = new NeuroDjlModel();
    private volatile Path modelDirectory;
    private volatile String modelName;
    private volatile boolean loading;
    private volatile String lastError = "";

    private long lastAge = Long.MIN_VALUE;
    private int lastTargetId = -1;
    private Rotation previousRotation;
    private Prediction cached;

    public record Prediction(NeuroFeatures features, NeuroModel.NeuroAction action) {
        public static Prediction fallback(NeuroFeatures features) {
            return new Prediction(features, NeuroModel.NeuroAction.ZERO);
        }
    }

    public void configure(Path directory, String name) {
        modelDirectory = directory;
        modelName = name;
    }

    public void reloadAsync(Consumer<String> reporter) {
        Path directory = modelDirectory;
        String name = modelName;
        if (directory == null || name == null || loading) {
            return;
        }

        loading = true;
        Thread loader = new Thread(() -> {
            try {
                NeuroDjL.init();
                NeuroDjlModel fresh = new NeuroDjlModel();
                if (Files.isRegularFile(directory.resolve(name + ".pt")) && fresh.load(directory, name)) {
                    Minecraft.getInstance().execute(() -> {
                        NeuroDjlModel previous = model;
                        model = fresh;
                        reset();
                        if (previous != null) {
                            previous.close();
                        }
                        reporter.accept("модель загружена: " + directory);
                    });
                } else {
                    fresh.close();
                    lastError = "model not found: " + directory;
                    reporter.accept("модель не найдена: " + directory);
                }
            } catch (Throwable throwable) {
                lastError = throwable.getMessage() == null ? throwable.getClass().getSimpleName() : throwable.getMessage();
                reporter.accept("ошибка загрузки модели: " + lastError);
            } finally {
                loading = false;
            }
        }, "PvpTrainer-ModelLoader");
        loader.setDaemon(true);
        loader.start();
    }

    public boolean isLoaded() {
        NeuroDjlModel active = model;
        return active != null && active.isLoaded();
    }

    public boolean isLoading() {
        return loading;
    }

    public String lastError() {
        return lastError;
    }

    public void reset() {
        encoder.reset();
        NeuroDjlModel active = model;
        if (active != null) {
            active.reset();
        }
        previousRotation = null;
        cached = null;
        lastAge = Long.MIN_VALUE;
        lastTargetId = -1;
    }

    public Prediction predict(LivingEntity target, Rotation current) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return Prediction.fallback(null);
        }

        long age = mc.player.tickCount;
        if (age == lastAge && cached != null) {
            return cached;
        }

        if (lastAge == Long.MIN_VALUE) {
            reset();
        }
        lastAge = age;
        if (target.getId() != lastTargetId) {
            lastTargetId = target.getId();
            NeuroDjlModel currentModel = model;
            if (currentModel != null) {
                currentModel.reset();
            }
            previousRotation = null;
        }

        Rotation previous = previousRotation != null ? previousRotation : current;
        encoder.onTick();
        NeuroFeatures features = encoder.encode(
                target,
                current.getYaw(),
                current.getPitch(),
                previous.getYaw(),
                previous.getPitch()
        );
        NeuroDjlModel active = model;
        NeuroModel.NeuroAction action = active != null && active.isLoaded()
                ? active.predict(features.toArray())
                : NeuroModel.NeuroAction.ZERO;
        previousRotation = current;
        cached = new Prediction(features, action);
        return cached;
    }

    public void onAttack(Entity entity) {
        if (entity instanceof LivingEntity target) {
            encoder.onAttack(target);
        }
    }

    public void close() {
        NeuroDjlModel active = model;
        if (active != null) {
            active.close();
        }
        reset();
    }
}
