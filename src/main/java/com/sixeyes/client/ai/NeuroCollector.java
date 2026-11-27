package com.sixeyes.client.ai;

import com.sixeyes.client.util.other.ChatUtil;
import com.sixeyes.client.util.rotation.Rotation;
import com.sixeyes.client.util.rotation.RotationManager;
import com.sixeyes.client.util.rotation.RotationUtil;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;

import java.io.File;
import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Continuous recorder. It runs while a target is available and writes every tick.
 */
public final class NeuroCollector {
    public static final String SESSION_DIR = "sixeyes/ai/sessions";

    private static final DateTimeFormatter FILE_TIME = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss_SSS");
    private static final double MAX_TARGET_DISTANCE = 8.0;
    private static final float TARGET_FOV = 120f;

    private final NeuroFeatureEncoder encoder = new NeuroFeatureEncoder();

    private NeuroSessionWriter writer;
    private NeuroFeatures pending;
    private int pendingTargetId;
    private int pendingSegmentId;
    private int segmentId;
    private int lastTargetId = -1;
    private LivingEntity lastAttacked;
    private boolean clickFlag;
    private float clickUvX;
    private float clickUvY;
    private boolean swingHit;
    private boolean running;
    private long samples;
    private String source = "human";
    private Path sessionDirectory;
    private String extraMetadata = "";

    public void start(String source) {
        start(source, null, "");
    }

    /**
     * Starts a recorder with a custom session directory and metadata labels.
     *
     * <p>The PvP trainer uses this overload to keep profile-specific sessions separate and to
     * write {@code profile} / {@code scenario} into the session header.
     */
    public void start(String source, Path sessionDirectory, String extraMetadata) {
        if (running) {
            return;
        }
        this.source = source;
        this.sessionDirectory = sessionDirectory;
        this.extraMetadata = extraMetadata == null ? "" : extraMetadata;
        encoder.reset();
        pending = null;
        segmentId = 0;
        lastTargetId = -1;
        lastAttacked = null;
        clickFlag = false;
        clickUvX = 0f;
        clickUvY = 0f;
        swingHit = false;
        samples = 0L;
        this.writer = null;
        running = true;
        notifyPlayer("Neuro: запись начнётся при появлении цели");
    }

    public void stop() {
        if (!running) {
            return;
        }
        running = false;
        pending = null;
        if (writer != null) {
            Path file = writer.file();
            long dropped = writer.dropped();
            writer.close();
            writer = null;
            notifyPlayer("Neuro: записано " + samples + " сэмплов в " + file
                    + (dropped > 0 ? " (потеряно " + dropped + ")" : ""));
        } else {
            notifyPlayer("Neuro: сэмплов нет, файл не создан");
        }
        encoder.reset();
    }

    public Path activeFile() {
        return writer == null ? null : writer.file();
    }

    public boolean isRunning() {
        return running;
    }

    public void onTick() {
        Minecraft mc = Minecraft.getInstance();
        if (!running || mc.player == null || mc.level == null) {
            return;
        }

        encoder.onTick();
        LivingEntity target = resolveTarget();
        if (target == null) {
            pending = null;
            lastTargetId = -1;
            encoder.resetPlayerRotationTracking();
            return;
        }

        if (target.getId() != lastTargetId) {
            lastTargetId = target.getId();
            segmentId++;
        }

        NeuroFeatures features = encoder.encode(target);

        if (pending != null) {
            float dyaw = Mth.wrapDegrees(mc.player.getYRot() - pending.player().yaw());
            float dpitch = mc.player.getXRot() - pending.player().pitch();
            NeuroLabels labels = new NeuroLabels(
                    dyaw,
                    dpitch,
                    clickFlag ? 1f : 0f,
                    clickUvX,
                    clickUvY,
                    swingHit ? 1f : 0f
            );
            if (writer == null && !openWriter()) {
                return;
            }
            writer.write(new NeuroSample(
                    pending,
                    labels,
                    encoder.tick(),
                    pendingSegmentId,
                    pendingTargetId,
                    currentSource()
            ));
            samples++;
            clickFlag = false;
            clickUvX = 0f;
            clickUvY = 0f;
            swingHit = false;
        }

        pending = features;
        pendingTargetId = target.getId();
        pendingSegmentId = segmentId;
    }

    public void onAttack(Entity entity) {
        Minecraft mc = Minecraft.getInstance();
        if (!running || mc.player == null || !(entity instanceof LivingEntity target)) {
            return;
        }

        encoder.onAttack(target);
        lastAttacked = target;

        if (target.getId() != pendingTargetId) {
            return;
        }

        clickFlag = true;

        Rotation look = new Rotation(mc.player.getYRot(), mc.player.getXRot());
        NeuroAim.AimResult result = NeuroAim.at(target, mc.player.getEyePosition(), look);
        clickUvX = result.uvX();
        clickUvY = result.uvY();
        swingHit = result.hit();
        encoder.setLastSwingHit(result.hit());
    }

    public long samples() {
        return samples;
    }

    private boolean openWriter() {
        try {
            Minecraft mc = Minecraft.getInstance();
            Path directory = sessionDirectory != null
                    ? sessionDirectory
                    : Paths.get(mc.gameDirectory.getAbsolutePath(), SESSION_DIR);
            String sessionId = LocalDateTime.now().format(FILE_TIME) + "_" + sanitize(serverName());
            String metadata = "session_id=" + sessionId
                    + "; server=" + serverName()
                    + "; sensitivity=" + mc.options.sensitivity().get()
                    + "; fov=" + mc.options.fov().get()
                    + "; source=" + source
                    + (extraMetadata.isBlank() ? "" : "; " + extraMetadata.replace('\n', ' '));
            writer = NeuroSessionWriter.open(directory, sessionId, metadata);
            notifyPlayer("Neuro: запись в " + writer.file());
            return true;
        } catch (IOException e) {
            notifyPlayer("Neuro: не удалось открыть датасет: " + e.getMessage());
            e.printStackTrace();
            running = false;
            return false;
        }
    }

    private void notifyPlayer(String message) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            ChatUtil.INSTANCE.send(message);
        } else {
            System.out.println("[Neuro] " + message);
        }
    }

    private String currentSource() {
        if (RotationManager.INSTANCE.isActive()) {
            return "policy";
        }
        return source;
    }

    private LivingEntity resolveTarget() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.crosshairPickEntity instanceof LivingEntity targeted && isValid(targeted)) {
            return targeted;
        }
        if (lastAttacked != null && isValid(lastAttacked) && inFov(lastAttacked)) {
            return lastAttacked;
        }

        LivingEntity best = null;
        double bestAngularDistance = Double.MAX_VALUE;
        if (mc.player == null || mc.level == null) {
            return null;
        }
        float yaw = mc.player.getYRot();
        float pitch = mc.player.getXRot();
        for (Entity entity : mc.level.entitiesForRendering()) {
            if (!(entity instanceof LivingEntity living) || !isValid(living) || !inFov(living)) {
                continue;
            }
            Rotation at = RotationUtil.INSTANCE.getRotationToVec(living.getBoundingBox().getCenter(), mc.player.getEyePosition());
            double angularDistance = Math.abs(Mth.wrapDegrees(at.getYaw() - yaw))
                    + Math.abs(at.getPitch() - pitch);
            if (angularDistance < bestAngularDistance) {
                bestAngularDistance = angularDistance;
                best = living;
            }
        }
        return best;
    }

    private boolean isValid(LivingEntity entity) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || entity == mc.player || entity.isRemoved() || !entity.isAlive()) {
            return false;
        }
        if (entity instanceof ArmorStand) {
            return false;
        }
        if (entity.level() != mc.level) {
            return false;
        }
        double distance = mc.player.getEyePosition().distanceTo(entity.getBoundingBox().getCenter());
        return distance <= MAX_TARGET_DISTANCE;
    }

    private boolean inFov(LivingEntity entity) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) {
            return false;
        }
        Rotation at = RotationUtil.INSTANCE.getRotationToVec(entity.getBoundingBox().getCenter(), mc.player.getEyePosition());
        float yawDiff = Math.abs(Mth.wrapDegrees(at.getYaw() - mc.player.getYRot()));
        return yawDiff <= TARGET_FOV * 0.5f;
    }

    private String serverName() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getCurrentServer() != null && mc.getCurrentServer().ip != null) {
            return mc.getCurrentServer().ip;
        }
        return "singleplayer";
    }

    private static String sanitize(String value) {
        return value.replaceAll("[^a-zA-Z0-9._-]", "_");
    }
}
