package com.sixeyes.client.ai;

import com.sixeyes.client.util.rotation.GCDUtil;
import com.sixeyes.client.util.rotation.Rotation;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Keeps the DJL model, the feature encoder and the one-prediction-per-tick guard in one place.
 */
public final class NeuroRuntime {
    private static final NeuroRuntime INSTANCE = new NeuroRuntime();

    public static final String MODELS_DIR = "sixeyes/ai/models";
    public static final String FALLBACK_MODELS_DIR = "EvaWare/ai_models";

    private final NeuroFeatureEncoder encoder = new NeuroFeatureEncoder();
    private volatile NeuroDjlModel model = new NeuroDjlModel();
    private final Object loadLock = new Object();
    private final List<Consumer<String>> pendingLoadCallbacks = new ArrayList<>();
    private boolean loading;
    private boolean loadAttempted;
    private int loadGeneration;
    private long lastAge = Long.MIN_VALUE;
    private int lastTargetId = -1;
    private Rotation cached;
    private Rotation previousApplied;

    private NeuroRuntime() {
    }

    public static NeuroRuntime getInstance() {
        return INSTANCE;
    }

    public NeuroModel model() {
        return model;
    }

    public boolean isLoaded() {
        NeuroDjlModel active = model;
        return active != null && active.isLoaded();
    }

    public void loadDefaultModel() {
        requestLoad(null, true);
    }

    public void reloadModel() {
        encoder.reset();
        previousApplied = null;
        cached = null;
        requestLoad(null, false);
    }

    public void reloadModel(Consumer<String> completion) {
        encoder.reset();
        previousApplied = null;
        cached = null;
        requestLoad(completion, false);
    }

    public void reset() {
        encoder.reset();
        NeuroDjlModel active = model;
        if (active != null) {
            active.reset();
        }
        cached = null;
        previousApplied = null;
        lastAge = Long.MIN_VALUE;
        lastTargetId = -1;
    }

    public Rotation process(LivingEntity target, Rotation current, Rotation targetRotation) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return current;
        }

        NeuroDjlModel active = model;
        if (active == null || !active.isLoaded()) {
            loadDefaultModel();
            active = model;
            if (active == null || !active.isLoaded()) {
                return fallback(current, targetRotation);
            }
        }

        long age = mc.player.tickCount;
        if (age != lastAge) {
            if (lastAge == Long.MIN_VALUE) {
                encoder.reset();
                previousApplied = null;
            }
            lastAge = age;
            if (target.getId() != lastTargetId) {
                lastTargetId = target.getId();
                active.reset();
            }

            Rotation appliedNow = current;
            Rotation appliedPrevious = previousApplied != null ? previousApplied : current;

            encoder.onTick();
            NeuroFeatures features = encoder.encode(
                    target,
                    appliedNow.getYaw(),
                    appliedNow.getPitch(),
                    appliedPrevious.getYaw(),
                    appliedPrevious.getPitch()
            );
            NeuroModel.NeuroAction action = active.predict(features.toArray());
            float dyaw = clamp(action.dyaw(), -60f, 60f);
            float dpitch = clamp(action.dpitch(), -60f, 60f);

            // Apply GCD quantization to avoid Intave/HolyWorld type A detection
            float gcd = GCDUtil.INSTANCE.getGCD();
            if (gcd > 1e-6f) {
                dyaw = Math.round(dyaw / gcd) * gcd;
                dpitch = Math.round(dpitch / gcd) * gcd;
            }

            cached = new Rotation(
                    appliedNow.getYaw() + dyaw,
                    Mth.clamp(appliedNow.getPitch() + dpitch, -90f, 90f)
            );
            previousApplied = appliedNow;
        }
        return cached != null ? cached : current;
    }

    public Rotation fallback(Rotation current, Rotation target) {
        float dYaw = Mth.wrapDegrees(target.getYaw() - current.getYaw());
        float dPitch = target.getPitch() - current.getPitch();
        return new Rotation(
                current.getYaw() + clamp(dYaw, -4f, 4f),
                Mth.clamp(current.getPitch() + clamp(dPitch, -3f, 3f), -90f, 90f)
        );
    }

    private void requestLoad(Consumer<String> completion, boolean onlyIfNotAttempted) {
        synchronized (loadLock) {
            if (onlyIfNotAttempted) {
                if (loadAttempted || isLoaded()) {
                    return;
                }
                loadAttempted = true;
            } else {
                loadAttempted = true;
            }
            loadGeneration++;
            if (completion != null) {
                pendingLoadCallbacks.add(completion);
            }
            if (loading) {
                return;
            }
            loading = true;
        }
        startLoadWorker();
    }

    private void startLoadWorker() {
        Thread loader = new Thread(() -> {
            while (true) {
                int generation;
                synchronized (loadLock) {
                    generation = loadGeneration;
                }

                LoadAttempt attempt;
                try {
                    attempt = loadFromDisk();
                } catch (Throwable throwable) {
                    throwable.printStackTrace();
                    attempt = new LoadAttempt(
                            null,
                            "Neuro: ошибка загрузки модели: " + rootCauseMessage(throwable),
                            false
                    );
                }

                NeuroDjlModel previous = null;
                List<Consumer<String>> callbacks;
                synchronized (loadLock) {
                    if (generation != loadGeneration) {
                        if (attempt.model() != null) {
                            attempt.model().close();
                        }
                        continue;
                    }
                    if (attempt.model() != null) {
                        previous = model;
                        model = attempt.model();
                    }
                    loading = false;
                    callbacks = new ArrayList<>(pendingLoadCallbacks);
                    pendingLoadCallbacks.clear();
                }

                Minecraft mc = Minecraft.getInstance();
                if (previous != null) {
                    mc.execute(previous::close);
                }
                System.out.println("[Neuro] " + stripChatPrefix(attempt.message()));
                if (!callbacks.isEmpty()) {
                    String completionMessage = attempt.message();
                    mc.execute(() -> callbacks.forEach(callback -> callback.accept(completionMessage)));
                }
                return;
            }
        }, "Neuro-ModelLoader");
        loader.setDaemon(true);
        loader.start();
    }

    private LoadAttempt loadFromDisk() {
        NeuroDjL.init();
        Minecraft mc = Minecraft.getInstance();
        Path directory = Paths.get(mc.gameDirectory.getAbsolutePath(), MODELS_DIR);
        Path modelFile = directory.resolve(NeuroTrainer.MODEL_NAME + ".pt");
        if (!Files.exists(modelFile)) {
            Path fallback = Paths.get(mc.gameDirectory.getAbsolutePath(), FALLBACK_MODELS_DIR);
            if (Files.exists(fallback.resolve(NeuroTrainer.MODEL_NAME + ".pt"))) {
                directory = fallback;
                modelFile = directory.resolve(NeuroTrainer.MODEL_NAME + ".pt");
            }
        }
        if (!Files.exists(modelFile)) {
            return new LoadAttempt(null, "Neuro: модель не найдена в " + directory, false);
        }

        NeuroDjlModel fresh = new NeuroDjlModel();
        if (fresh.load(directory, NeuroTrainer.MODEL_NAME)) {
            return new LoadAttempt(fresh, "model loaded from " + directory, true);
        }

        String detail = fresh.lastLoadError();
        fresh.close();
        if (detail == null || detail.isBlank()) {
            detail = "не удалось прочитать файл " + modelFile;
        }
        return new LoadAttempt(null, "Neuro: ошибка загрузки модели: " + detail, false);
    }

    private static String rootCauseMessage(Throwable throwable) {
        Throwable root = throwable;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        String message = root.getMessage();
        return message != null && !message.isBlank() ? message : root.getClass().getSimpleName();
    }

    private static String stripChatPrefix(String message) {
        return message.startsWith("Neuro: ") ? message.substring("Neuro: ".length()) : message;
    }

    private record LoadAttempt(NeuroDjlModel model, String message, boolean loaded) {
    }

    public void onAttack(Entity entity) {
        Minecraft mc = Minecraft.getInstance();
        if (!(entity instanceof LivingEntity target) || mc.player == null) {
            return;
        }
        encoder.onAttack(target);
        Rotation aimRotation = cached != null
                ? cached
                : new Rotation(mc.player.getYRot(), mc.player.getXRot());
        NeuroAim.AimResult aim = NeuroAim.at(
                target,
                mc.player.getEyePosition(),
                aimRotation
        );
        encoder.setLastSwingHit(aim.hit());
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
