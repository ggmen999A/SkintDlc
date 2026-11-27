package com.sixeyes.module.modules.combat

import com.sixeyes.client.ai.NeuroCollector
import com.sixeyes.client.ai.NeuroRuntime
import com.sixeyes.client.ai.NeuroTrainer
import com.sixeyes.client.extensions.COMBAT
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.util.other.ChatUtil
import com.sixeyes.event.events.PacketSendEvent
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import net.minecraft.network.protocol.game.ServerboundInteractPacket
import net.minecraft.world.entity.LivingEntity
import sweetie.evaware.flora.api.Commando
import java.nio.file.Paths
import kotlin.math.roundToInt

object NeuroAIModule : Module(
    name = "NeuroAI",
    category = COMBAT,
    description = "Records human play and controls PyTorch GRU AI rotation",
    subCategory = SubCategory.ATTACK
) {
    val collector = NeuroCollector()
    val trainer = NeuroTrainer()

    val record = boolean("Record", true, "Record human play into dataset")
    val epochs = number("Epochs", 10.0, 1.0, 100.0, 1.0, 0, "", "Training epochs")
    val trainNow = boolean("Train Now", false, "Start training on recorded sessions")
    val reloadModel = boolean("Reload Model", false, "Reload model from disk")

    init {
        trainNow.addListener { shouldTrain ->
            if (shouldTrain) {
                trainNow.set(false)
                train()
            }
        }
        reloadModel.addListener { shouldReload ->
            if (shouldReload) {
                reloadModel.set(false)
                loadModel()
            }
        }
    }

    override fun onEnable() {
        NeuroRuntime.getInstance().reloadModel()
        if (record.value) {
            collector.start("human")
        }
    }

    override fun onDisable() {
        collector.stop()
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        if (record.value && !collector.isRunning) {
            collector.start("human")
        } else if (!record.value && collector.isRunning) {
            collector.stop()
        }

        if (collector.isRunning) {
            collector.onTick()
        }
    }

    @Commando
    fun onPacketSend(event: PacketSendEvent) {
        val packet = event.packet
        if (packet is ServerboundInteractPacket) {
            val level = mc.level ?: return
            val target = level.getEntity(packet.entityId)
            if (target is LivingEntity) {
                onAttack(target)
            }
        }
    }

    fun onAttack(target: LivingEntity) {
        collector.onAttack(target)
        NeuroRuntime.getInstance().onAttack(target)
    }

    fun loadModel() {
        val runtime = NeuroRuntime.getInstance()
        runtime.reloadModel { message -> ChatUtil.send(message) }
    }

    fun train() {
        if (trainer.isRunning) {
            ChatUtil.warn("Neuro: тренировка уже идёт!")
            return
        }

        val gameDir = mc.gameDirectory
        val sessions = Paths.get(gameDir.absolutePath, NeuroCollector.SESSION_DIR)
        val models = Paths.get(gameDir.absolutePath, NeuroRuntime.MODELS_DIR)
        val epochCount = epochs.value.roundToInt().coerceAtLeast(1)

        val wasRecording = collector.isRunning
        if (wasRecording) {
            collector.stop()
        }

        ChatUtil.info("Neuro: обучение запущено ($epochCount эпох)...")
        trainer.trainAsync(sessions, models, epochCount) { message ->
            mc.execute {
                ChatUtil.send(message)
                val saved = message.startsWith("Neuro: модель сохранена")
                val failed = message.startsWith("Neuro: ошибка обучения")
                        || message.startsWith("Neuro: нет ")
                        || message.startsWith("Neuro: слишком мало")

                if (saved) {
                    NeuroRuntime.getInstance().reloadModel()
                }
                if ((saved || failed) && wasRecording && record.value && isEnabled()) {
                    collector.start("human")
                }
            }
        }
    }
}
