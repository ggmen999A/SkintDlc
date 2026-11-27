package com.sixeyes.module.modules.combat

import com.sixeyes.client.ai.NeuroAim
import com.sixeyes.client.ai.NeuroCollector
import com.sixeyes.client.ai.NeuroTrainer
import com.sixeyes.client.ai.PvpTrainerLogger
import com.sixeyes.client.ai.PvpTrainerRuntime
import com.sixeyes.client.extensions.COMBAT
import com.sixeyes.client.extensions.SubCategory
import com.sixeyes.client.extensions.box
import com.sixeyes.client.extensions.inGame
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.extensions.safeRun
import com.sixeyes.client.util.inventory.PvpItemSnapshot
import com.sixeyes.client.util.other.ChatUtil
import com.sixeyes.client.util.rotation.MoveFixMode
import com.sixeyes.client.util.rotation.Rotation
import com.sixeyes.client.util.rotation.RotationManager
import com.sixeyes.client.util.rotation.RotationUtil
import com.sixeyes.event.events.PacketSendEvent
import com.sixeyes.event.events.PlayerUpdateEvent
import com.sixeyes.module.Module
import net.minecraft.core.component.DataComponents
import net.minecraft.network.protocol.game.ServerboundInteractPacket
import net.minecraft.network.protocol.game.ServerboundPunchPacket
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket
import net.minecraft.network.protocol.game.ServerboundUseItemPacket
import net.minecraft.util.Mth
import net.minecraft.world.InteractionHand
import net.minecraft.world.effect.MobEffects
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.player.Player
import net.minecraft.world.item.Items
import net.minecraft.world.item.component.SwingAnimation
import sweetie.evaware.flora.api.Commando
import java.nio.file.Files
import java.nio.file.Paths

/**
 * Local PvP training bot with a profile-based dataset, decision log and GRU model lifecycle.
 */
object PvpTraiinerBot : Module(
    name = "PvpTraiinerBot",
    category = COMBAT,
    description = "Trains local PvP profiles, records datasets and logs model decisions",
    subCategory = SubCategory.ATTACK
) {
    private const val MODEL_NAME = "pvp_trainer_gru"
    private const val SESSION_ROOT = "sixeyes/ai/pvp_sessions"
    private const val MODEL_ROOT = "sixeyes/ai/models/pvp_trainer"
    private const val LOG_ROOT = "sixeyes/ai/logs"
    private const val ITEM_ROOT = "sixeyes/ai/items"

    enum class TrainerMode(val displayName: String, val usesTickLoop: Boolean) {
        TRAINING("Training", true),
        RECORD_DATASET("Record Dataset", true),
        FINETUNE("Finetune", false),
        VIEW_LOG("View Log", false),
        COPY_ITEM("Copy Item", false);

        companion object {
            val names: List<String> = entries.map { it.displayName }

            fun fromName(name: String): TrainerMode =
                entries.firstOrNull { it.displayName.equals(name, ignoreCase = true) } ?: TRAINING
        }
    }

    enum class PvpProfile(val displayName: String, val directoryName: String) {
        NETHER_OP("NetherOp", "nether_op"),
        NETHER_POT("NetherPot", "nether_pot"),
        CUSTOM("Custom", "custom");

        companion object {
            val names: List<String> = entries.map { it.displayName }

            fun fromName(name: String): PvpProfile =
                entries.firstOrNull { it.displayName.equals(name, ignoreCase = true) } ?: NETHER_OP
        }
    }

    enum class RuntimeState(val displayName: String) {
        IDLE("Idle"),
        PENDING("Waiting for world"),
        READY("Ready"),
        ERROR("Error");
    }

    data class RuntimeSnapshot(
        val mode: TrainerMode,
        val profile: PvpProfile,
        val state: RuntimeState,
        val sessionTicks: Long,
        val modelLoaded: Boolean,
        val recording: Boolean,
        val trainingRunning: Boolean,
        val lastError: String?
    )

    private val modeSetting = enum(
        name = "Mode",
        defaultValue = TrainerMode.TRAINING,
        nameMapper = { it.displayName },
        description = "Module lifecycle mode"
    )
    private val profileSetting = enum(
        name = "Profile",
        defaultValue = PvpProfile.NETHER_OP,
        nameMapper = { it.displayName },
        description = "PvP profile used for behavior, datasets and models"
    )
    private val singleplayerOnlySetting = boolean(
        name = "Singleplayer Only",
        value = true,
        description = "Restrict the bot to local training worlds"
    )
    private val useModelSetting = boolean(
        name = "Use Model",
        value = true,
        description = "Use the profile GRU model when it is loaded",
        isVisible = { mode == TrainerMode.TRAINING }
    )
    private val trainFromScratchSetting = boolean(
        name = "From Scratch",
        value = false,
        description = "Ignore the existing profile model and train a fresh GRU",
        isVisible = { mode == TrainerMode.FINETUNE }
    )
    private val trainNowSetting = boolean(
        name = "Train Now",
        value = false,
        description = "Train or continue the selected profile model",
        isVisible = { mode == TrainerMode.FINETUNE }
    )
    private val reloadModelSetting = boolean(
        name = "Reload Model",
        value = false,
        description = "Reload the selected profile model from disk",
        isVisible = { mode == TrainerMode.TRAINING || mode == TrainerMode.FINETUNE }
    )
    private val printLatestLogSetting = boolean(
        name = "Print Latest Log",
        value = false,
        description = "Print the last lines of the newest decision log",
        isVisible = { mode == TrainerMode.VIEW_LOG }
    )
    private val copyItemNowSetting = boolean(
        name = "Copy Now",
        value = false,
        description = "Save the client-visible description of the main-hand item",
        isVisible = { mode == TrainerMode.COPY_ITEM }
    )
    private val spawnBotSetting = boolean(
        name = "Spawn Bot",
        value = false,
        description = "Create a persistent sparring bot near the local player"
    )
    private val teleportBotHereSetting = boolean(
        name = "TP Bot Here",
        value = false,
        description = "Teleport the sparring bot to the local player"
    )
    private val teleportToBotSetting = boolean(
        name = "TP To Bot",
        value = false,
        description = "Teleport the local player to the sparring bot"
    )
    private val removeBotSetting = boolean(
        name = "Remove Bot",
        value = false,
        description = "Remove the current sparring bot"
    )
    private val printStatusSetting = boolean(
        name = "Print Status",
        value = false,
        description = "Print the current recording, model and training state in chat"
    )

    val mode by modeSetting
    val profile by profileSetting
    val singleplayerOnly by singleplayerOnlySetting
    val useModel by useModelSetting
    val trainFromScratch by trainFromScratchSetting
    val printStatus by printStatusSetting
    val autoSpawnBot by boolean(
        name = "Auto Spawn Bot",
        value = true,
        description = "Spawn the sparring bot automatically in Training and Record Dataset modes",
        isVisible = { mode == TrainerMode.TRAINING || mode == TrainerMode.RECORD_DATASET }
    )
    val botHealth by number(
        name = "Bot Health",
        value = 20.0,
        min = 1.0,
        max = 100.0,
        step = 1.0,
        precision = 0,
        unit = "hp",
        description = "Maximum health of the sparring bot"
    )
    val botDamage by number(
        name = "Bot Damage",
        value = 4.0,
        min = 0.5,
        max = 20.0,
        step = 0.5,
        precision = 1,
        description = "Base melee damage of the sparring bot"
    )
    val botSpeed by number(
        name = "Bot Speed",
        value = 0.32,
        min = 0.1,
        max = 0.7,
        step = 0.01,
        precision = 2,
        description = "Movement speed of the sparring bot"
    )
    val botSpawnDistance by number(
        name = "Bot Spawn Distance",
        value = 3.5,
        min = 1.0,
        max = 16.0,
        step = 0.5,
        precision = 1,
        unit = "m",
        description = "Distance from the player where the sparring bot appears"
    )
    val botGear by boolean(
        name = "Bot Gear",
        value = true,
        description = "Give the sparring bot netherite sword and armor"
    )

    val targetRange by number(
        name = "Target Range",
        value = 4.2,
        min = 1.0,
        max = 8.0,
        step = 0.05,
        precision = 2,
        unit = "m",
        description = "Maximum distance to the training target",
        isVisible = { mode == TrainerMode.TRAINING }
    )
    val targetFov by number(
        name = "Target FOV",
        value = 180.0,
        min = 15.0,
        max = 180.0,
        step = 1.0,
        precision = 0,
        unit = "°",
        description = "Field of view used to find the training target",
        isVisible = { mode == TrainerMode.TRAINING }
    )
    val attackRange by number(
        name = "Attack Range",
        value = 3.0,
        min = 1.0,
        max = 4.5,
        step = 0.05,
        precision = 2,
        unit = "m",
        description = "Maximum distance for a controlled attack",
        isVisible = { mode == TrainerMode.TRAINING }
    )
    val maxRotationStep by number(
        name = "Max Rotation Step",
        value = 14.0,
        min = 1.0,
        max = 60.0,
        step = 1.0,
        precision = 0,
        unit = "°",
        description = "Safety limit applied to model and fallback rotation changes",
        isVisible = { mode == TrainerMode.TRAINING }
    )
    val attackCooldown by number(
        name = "Attack Cooldown",
        value = 0.85,
        min = 0.5,
        max = 1.0,
        step = 0.05,
        precision = 2,
        description = "Vanilla attack charge required before attacking",
        isVisible = { mode == TrainerMode.TRAINING }
    )
    val potionHealth by number(
        name = "Potion Health",
        value = 8.0,
        min = 1.0,
        max = 20.0,
        step = 0.5,
        precision = 1,
        unit = "hp",
        description = "NetherPot throws instant-health splash potions below this health",
        isVisible = { mode == TrainerMode.TRAINING && profile == PvpProfile.NETHER_POT }
    )
    val potionCooldown by number(
        name = "Potion Cooldown",
        value = 8.0,
        min = 1.0,
        max = 60.0,
        step = 1.0,
        precision = 0,
        unit = "s",
        description = "Minimum delay between potion throws",
        isVisible = { mode == TrainerMode.TRAINING && profile == PvpProfile.NETHER_POT }
    )
    private val logEnabledSetting = boolean(
        name = "Log Enabled",
        value = true,
        description = "Write a technical decision trace to sixeyes/ai/logs/"
    )
    val logEnabled by logEnabledSetting
    private val logDetailSetting = enum(
        name = "Log Detail",
        defaultValue = PvpTrainerLogger.Detail.COMPACT,
        description = "Compact logs key diagnostics; detailed logs all model features"
    )
    val logDetail by logDetailSetting
    val logEveryTicks by number(
        name = "Log Every",
        value = 5.0,
        min = 1.0,
        max = 100.0,
        step = 1.0,
        precision = 0,
        unit = "ticks",
        description = "Decision log interval; repeated tick logging is suppressed",
        isVisible = { logEnabled }
    )
    val newLogFilePerSession by boolean(
        name = "New File Per Session",
        value = true,
        description = "Create a fresh .txt log for each module session",
        isVisible = { logEnabled }
    )
    val epochs by number(
        name = "Epochs",
        value = 10.0,
        min = 1.0,
        max = 100.0,
        step = 1.0,
        precision = 0,
        description = "Training epochs for the selected profile model",
        isVisible = { mode == TrainerMode.FINETUNE }
    )

    private val collector = NeuroCollector()
    private val trainer = NeuroTrainer()
    private val runtime = PvpTrainerRuntime()
    private val opponent = PvpTrainerOpponent()
    private var logger: PvpTrainerLogger? = null

    private var activeMode: TrainerMode? = null
    private var activeProfile: PvpProfile? = null
    private var runtimeState = RuntimeState.IDLE
    private var sessionTicks = 0L
    private var lastError: String? = null
    private var currentTarget: LivingEntity? = null
    private var lastPotionTime = 0L

    init {
        modeSetting.addListener { resetRuntimeState() }
        profileSetting.addListener { resetRuntimeState() }
        singleplayerOnlySetting.addListener { resetRuntimeState() }
        useModelSetting.addListener { resetRuntimeState() }
        logEnabledSetting.addListener { resetRuntimeState() }
        logDetailSetting.addListener { resetRuntimeState() }

        trainNowSetting.addListener { requested ->
            if (requested) {
                trainNowSetting.set(false)
                startTraining()
            }
        }
        reloadModelSetting.addListener { requested ->
            if (requested) {
                reloadModelSetting.set(false)
                reloadProfileModel()
            }
        }
        printLatestLogSetting.addListener { requested ->
            if (requested) {
                printLatestLogSetting.set(false)
                printLatestLog()
            }
        }
        copyItemNowSetting.addListener { requested ->
            if (requested) {
                copyItemNowSetting.set(false)
                copyMainHandItem()
            }
        }
        printStatusSetting.addListener { requested ->
            if (requested) {
                printStatusSetting.set(false)
                printStatus()
            }
        }
        spawnBotSetting.addListener { requested ->
            if (requested) {
                spawnBotSetting.set(false)
                spawnOpponent()
            }
        }
        teleportBotHereSetting.addListener { requested ->
            if (requested) {
                teleportBotHereSetting.set(false)
                teleportBotHere()
            }
        }
        teleportToBotSetting.addListener { requested ->
            if (requested) {
                teleportToBotSetting.set(false)
                teleportToBot()
            }
        }
        removeBotSetting.addListener { requested ->
            if (requested) {
                removeBotSetting.set(false)
                removeOpponent()
            }
        }
    }

    val runtimeSnapshot: RuntimeSnapshot
        get() = RuntimeSnapshot(
            mode = activeMode ?: mode,
            profile = activeProfile ?: profile,
            state = runtimeState,
            sessionTicks = sessionTicks,
            modelLoaded = runtime.isLoaded,
            recording = collector.isRunning,
            trainingRunning = trainer.isRunning,
            lastError = lastError
        )

    val statusText: String
        get() {
            val snapshot = runtimeSnapshot
            return buildString {
                append("PvpTrainer: ")
                append(snapshot.mode.displayName)
                append(" / ")
                append(snapshot.profile.displayName)
                append(" — ")
                append(snapshot.state.displayName)
                if (snapshot.state == RuntimeState.READY && snapshot.mode.usesTickLoop) {
                    append(" (")
                    append(snapshot.sessionTicks)
                    append(" ticks)")
                }
                if (snapshot.mode == TrainerMode.TRAINING) {
                    append(", model=")
                    append(if (snapshot.modelLoaded) "loaded" else "fallback")
                }
                if (snapshot.recording) {
                    append(", recording")
                }
                if (snapshot.trainingRunning) {
                    append(", training")
                }
                snapshot.lastError?.let { error ->
                    append(": ")
                    append(error)
                }
            }
        }

    override fun onEnable() {
        resetRuntimeState()
    }

    override fun onDisable() {
        opponent.remove()
        stopSessionResources()
        runtime.close()
        clearRuntimeState()
    }

    override fun reset() {
        resetRuntimeState()
    }

    @Commando
    fun onUpdate(event: PlayerUpdateEvent) {
        if (!isEnabled()) return
        opponent.tick()

        when (runtimeState) {
            RuntimeState.PENDING -> initializeSession()
            RuntimeState.READY -> updateSession()
            RuntimeState.IDLE, RuntimeState.ERROR -> Unit
        }
    }

    @Commando
    fun onPacketSend(event: PacketSendEvent) {
        val packet = event.packet
        if (packet !is ServerboundInteractPacket) return

        val level = mc.level ?: return
        val target = level.getEntity(packet.entityId)
        if (target !is LivingEntity) return

        if (activeMode == TrainerMode.RECORD_DATASET) {
            collector.onAttack(target)
        }
        if (activeMode == TrainerMode.TRAINING && target == currentTarget) {
            runtime.onAttack(target)
            logger?.event(
                "ATTACK",
                sessionTicks,
                "target=${target.name.string}, model=${runtime.isLoaded}, ticks_since_start=$sessionTicks"
            )
        }
    }

    fun printStatus() {
        ChatUtil.info(statusText)
    }

    private fun resetRuntimeState() {
        if (!isEnabled()) {
            clearRuntimeState()
            return
        }

        stopSessionResources()
        activeMode = mode
        activeProfile = profile
        runtimeState = RuntimeState.PENDING
        sessionTicks = 0L
        lastError = null
        currentTarget = null
        lastPotionTime = 0L
    }

    private fun clearRuntimeState() {
        activeMode = null
        activeProfile = null
        runtimeState = RuntimeState.IDLE
        sessionTicks = 0L
        lastError = null
        currentTarget = null
    }

    private fun stopSessionResources() {
        if (collector.isRunning) {
            collector.stop()
        }
        logger?.let { activeLog ->
            activeLog.event("SESSION_STOP", sessionTicks, "state=$runtimeState")
            activeLog.close()
        }
        logger = null
        runtime.reset()
        currentTarget = null
    }

    private fun initializeSession() {
        if (!inGame) return

        if (singleplayerOnly && !mc.hasSingleplayerServer()) {
            failSession("singleplayer-only mode is enabled")
            return
        }

        runtimeState = RuntimeState.READY
        sessionTicks = 0L
        startSession()
        ChatUtil.success("PvpTrainer: режим ${mode.displayName} готов (${profile.displayName})")
        if (mode == TrainerMode.VIEW_LOG) {
            printLatestLog()
        }
    }

    private fun startSession() {
        runtime.configure(modelDirectory(), MODEL_NAME)
        openLogger()

        if (autoSpawnBot && (mode == TrainerMode.TRAINING || mode == TrainerMode.RECORD_DATASET)) {
            spawnOpponent()
        }

        when (mode) {
            TrainerMode.RECORD_DATASET -> {
                collector.start(
                    "human",
                    sessionDirectory(),
                    "profile=${profile.directoryName};scenario=human_recording"
                )
                ChatUtil.info(
                    "PvpTrainer: запись профиля ${profile.displayName} начата (сессий=${sessionCount()})"
                )
                logger?.event(
                    "RECORD_START",
                    0,
                    "profile=${profile.directoryName}, sessions=${sessionCount()}, directory=${sessionDirectory()}"
                )
            }
            TrainerMode.TRAINING -> {
                if (useModel) {
                    runtime.reloadAsync(::reportRuntimeMessage)
                }
                logger?.event(
                    "TRAIN_START",
                    0,
                    "profile=${profile.directoryName}, model=$MODEL_NAME, use_model=$useModel, sessions=${sessionCount()}"
                )
            }
            TrainerMode.FINETUNE -> {
                logger?.event(
                    "FINETUNE_READY",
                    0,
                    "profile=${profile.directoryName}, sessions=${sessionCount()}, from_scratch=$trainFromScratch"
                )
            }
            TrainerMode.VIEW_LOG -> Unit
            TrainerMode.COPY_ITEM -> Unit
        }
    }

    private fun updateSession() {
        if (!inGame) return

        if (singleplayerOnly && !mc.hasSingleplayerServer()) {
            opponent.remove()
            failSession("left the local world")
            return
        }

        sessionTicks++
        when (activeMode) {
            TrainerMode.RECORD_DATASET -> {
                if (!collector.isRunning) {
                    failSession("recording stopped unexpectedly")
                    return
                }
                collector.onTick()
                if (sessionTicks % 20L == 0L) {
                    logger?.event(
                        "RECORD_STATUS",
                        sessionTicks,
                        "samples=${collector.samples()}, file=${collector.activeFile()}"
                    )
                }
            }
            TrainerMode.TRAINING -> updateTraining()
            TrainerMode.FINETUNE, TrainerMode.VIEW_LOG, TrainerMode.COPY_ITEM, null -> Unit
        }
    }

    private fun updateTraining() {
        safeRun {
            if (player.isDeadOrDying) {
                currentTarget = null
                return@safeRun
            }

            if (profile == PvpProfile.NETHER_POT && tryUseHealingPotion()) {
                return@safeRun
            }

            val target = resolveTrainingTarget()
            if (target == null) {
                currentTarget = null
                if (sessionTicks % logEveryTicks.toLong() == 0L) {
                    logger?.event("NO_TARGET", sessionTicks, "range=$targetRange, fov=$targetFov")
                }
                return@safeRun
            }
            currentTarget = target

            val currentRotation = RotationManager.getServerRotation()
            val prediction = runtime.predict(target, currentRotation)
            val modelActive = useModel && runtime.isLoaded
            val nextRotation = if (modelActive) {
                applyModelRotation(currentRotation, prediction.action)
            } else {
                applyFallbackRotation(player, target, currentRotation)
            }
            RotationManager.setRotation(
                rotation = nextRotation,
                moveFix = MoveFixMode.OFF,
                gcd = true,
                keepTicks = 1
            )

            val serverRotation = RotationManager.getServerRotation()
            val aim = NeuroAim.at(target, player.eyePosition, serverRotation)
            val distance = RotationUtil.getDistanceToBox(target, player.eyePosition)

            if (shouldAttack(target, distance, aim.hit)) {
                performAttack(target)
            }

            if (sessionTicks % logEveryTicks.toLong() == 0L) {
                logger?.decision(
                    PvpTrainerLogger.Decision(
                        tick = sessionTicks,
                        profile = profile.displayName,
                        scenario = "training",
                        features = prediction.features?.toArray(),
                        prediction = if (modelActive) prediction.action else null,
                        action = if (modelActive) "model-rotation" else "fallback-rotation",
                        result = "aim=${aim.hit},distance=${"%.2f".format(distance)},attack_ready=${shouldAttack(target, distance, aim.hit)}",
                        reason = "profile=${profile.directoryName},max_step=$maxRotationStep"
                    )
                )
            }
        }
    }

    private fun resolveTrainingTarget(): LivingEntity? {
        val bot = opponent.bot
        if (bot != null) {
            return if (isValidTrainingTarget(bot)) bot else null
        }

        val locked = currentTarget
        if (locked != null && isValidTrainingTarget(locked)) {
            return locked
        }

        var best: LivingEntity? = null
        var bestDistance = Double.MAX_VALUE
        for (entity in mc.level?.entitiesForRendering() ?: emptyList()) {
            if (entity !is LivingEntity || !isValidTrainingTarget(entity)) continue
            val distance = RotationUtil.getDistanceToBox(entity)
            if (distance < bestDistance) {
                bestDistance = distance
                best = entity
            }
        }
        return best
    }

    private fun spawnOpponent() {
        if (!inGame) {
            ChatUtil.warn("PvpTrainer: войди в мир перед спавном бота")
            return
        }
        if (singleplayerOnly && !mc.hasSingleplayerServer()) {
            ChatUtil.warn("PvpTrainer: спавн бота доступен только в одиночном мире")
            return
        }

        val spawned = opponent.spawn(
            health = botHealth.toFloat(),
            attackDamage = botDamage.toFloat(),
            speed = botSpeed,
            spawnDistance = botSpawnDistance,
            gear = botGear
        )
        if (!spawned) {
            ChatUtil.error("PvpTrainer: интегрированный сервер недоступен")
        }
    }

    private fun teleportBotHere() {
        if (!inGame) {
            ChatUtil.warn("PvpTrainer: войди в мир перед телепортом бота")
            return
        }
        if (singleplayerOnly && !mc.hasSingleplayerServer()) {
            ChatUtil.warn("PvpTrainer: телепорт бота доступен только в одиночном мире")
            return
        }

        if (!opponent.teleportBotToPlayer()) {
            ChatUtil.error("PvpTrainer: интегрированный сервер недоступен")
        }
    }

    private fun teleportToBot() {
        if (!inGame) {
            ChatUtil.warn("PvpTrainer: войди в мир перед телепортом к боту")
            return
        }
        if (singleplayerOnly && !mc.hasSingleplayerServer()) {
            ChatUtil.warn("PvpTrainer: телепорт к боту доступен только в одиночном мире")
            return
        }

        if (!opponent.teleportPlayerToBot()) {
            ChatUtil.error("PvpTrainer: интегрированный сервер недоступен")
        }
    }

    private fun removeOpponent() {
        if (!inGame) {
            ChatUtil.warn("PvpTrainer: войди в мир перед удалением бота")
            return
        }
        if (singleplayerOnly && !mc.hasSingleplayerServer()) {
            ChatUtil.warn("PvpTrainer: удаление бота доступно только в одиночном мире")
            return
        }

        if (!opponent.remove()) {
            ChatUtil.error("PvpTrainer: интегрированный сервер недоступен")
        }
    }

    private fun isValidTrainingTarget(entity: LivingEntity): Boolean {
        val localPlayer = mc.player ?: return false
        if (entity === localPlayer || !entity.isAlive || entity.isRemoved || entity.health <= 0.0f) return false
        if (entity.isSpectator) return false
        if (!localPlayer.hasLineOfSight(entity)) return false
        if (RotationUtil.getDistanceToBox(entity) > targetRange) return false
        if (!RotationUtil.isInFov(entity, targetFov.toFloat())) return false
        return true
    }

    private fun applyModelRotation(
        current: Rotation,
        action: com.sixeyes.client.ai.NeuroModel.NeuroAction
    ): Rotation {
        val limit = maxRotationStep.toFloat()
        val dyaw = action.dyaw.coerceIn(-limit, limit)
        val dpitch = action.dpitch.coerceIn(-limit, limit)
        return Rotation(
            current.yaw + dyaw,
            (current.pitch + dpitch).coerceIn(-90.0f, 90.0f)
        )
    }

    private fun applyFallbackRotation(
        localPlayer: Player,
        target: LivingEntity,
        current: Rotation
    ): Rotation {
        val aimPoint = RotationUtil.getNearestPoint(localPlayer.eyePosition, target.box, 0.10)
        val ideal = RotationUtil.getRotationToVec(aimPoint, localPlayer.eyePosition)
        val limit = maxRotationStep.toFloat()
        val dyaw = Mth.wrapDegrees(ideal.yaw - current.yaw).coerceIn(-limit, limit)
        val dpitch = (ideal.pitch - current.pitch).coerceIn(-limit, limit)
        return Rotation(
            current.yaw + dyaw,
            (current.pitch + dpitch).coerceIn(-90.0f, 90.0f)
        )
    }

    private fun shouldAttack(target: LivingEntity, distance: Double, aimedAtTarget: Boolean): Boolean {
        val localPlayer = mc.player ?: return false
        if (distance > attackRange) return false
        if (!aimedAtTarget) return false
        if (localPlayer.getAttackStrengthScale(0.5f) < attackCooldown.toFloat()) return false
        if (localPlayer.isDeadOrDying || target.isDeadOrDying) return false
        return true
    }

    private fun performAttack(target: LivingEntity) {
        val localPlayer = mc.player ?: return
        val gameMode = mc.gameMode ?: return

        gameMode.attack(localPlayer, target)
        localPlayer.swing(
            InteractionHand.MAIN_HAND,
            localPlayer.mainHandItem.attackAnimation,
            false
        )
        localPlayer.connection.send(ServerboundPunchPacket.INSTANCE)
    }

    private fun tryUseHealingPotion(): Boolean {
        if (profile != PvpProfile.NETHER_POT) return false

        return safeRun {
            if (player.health > potionHealth.toFloat()) return@safeRun false

            val now = System.currentTimeMillis()
            if (now - lastPotionTime < potionCooldown * 1000.0) return@safeRun false

            val potionSlot = findInstantHealthPotionSlot() ?: return@safeRun false
            val originalSlot = player.inventory.selectedSlot

            if (originalSlot != potionSlot) {
                player.connection.send(ServerboundSetCarriedItemPacket(potionSlot))
            }
            val downRotation = Rotation(player.yRot, 90.0f)
            player.connection.send(
                ServerboundUseItemPacket(
                    InteractionHand.MAIN_HAND,
                    0,
                    downRotation.yaw,
                    downRotation.pitch
                )
            )
            player.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false)
            if (originalSlot != potionSlot) {
                player.connection.send(ServerboundSetCarriedItemPacket(originalSlot))
                player.inventory.selectedSlot = originalSlot
            }

            lastPotionTime = now
            logger?.event(
                "POTION_THROW",
                sessionTicks,
                "profile=${profile.displayName}, health=${player.health}, slot=$potionSlot"
            )
            true
        } ?: false
    }

    private fun findInstantHealthPotionSlot(): Int? {
        val localPlayer = mc.player ?: return null
        for (slot in 0 until 9) {
            val stack = localPlayer.inventory.nonEquipmentItems[slot]
            if (stack.item != Items.SPLASH_POTION) continue
            val contents = stack.get(DataComponents.POTION_CONTENTS) ?: continue
            if (contents.allEffects.any { it.effect == MobEffects.INSTANT_HEALTH }) {
                return slot
            }
        }
        return null
    }

    private fun openLogger() {
        if (!logEnabled || activeMode == TrainerMode.VIEW_LOG) return

        try {
            logger = PvpTrainerLogger.open(
                logDirectory(),
                profile.displayName,
                scenarioName(),
                logDetail,
                newLogFilePerSession
            )
            logger?.event(
                "SESSION_START",
                0,
                "mode=${mode.displayName}, profile=${profile.displayName}, log_file=${logger?.file()}"
            )
        } catch (exception: Exception) {
            logger = null
            ChatUtil.error("PvpTrainer: не удалось открыть журнал: ${exception.message}")
        }
    }

    private fun scenarioName(): String {
        return when (mode) {
            TrainerMode.TRAINING -> "training"
            TrainerMode.RECORD_DATASET -> "human_recording"
            TrainerMode.FINETUNE -> "finetune"
            TrainerMode.VIEW_LOG -> "log_view"
            TrainerMode.COPY_ITEM -> "item_copy"
        }
    }

    private fun startTraining() {
        if (activeMode != TrainerMode.FINETUNE && mode != TrainerMode.FINETUNE) {
            ChatUtil.warn("PvpTrainer: обучение доступно в режиме Finetune")
            return
        }
        if (trainer.isRunning) {
            ChatUtil.warn("PvpTrainer: обучение уже идёт")
            return
        }

        val sessions = sessionDirectory()
        val models = modelDirectory()
        val epochCount = epochs.toInt().coerceAtLeast(1)
        val continueTraining = !trainFromScratch

        if (continueTraining && !Files.isRegularFile(models.resolve("$MODEL_NAME.pt"))) {
            ChatUtil.warn("PvpTrainer: профильная модель не найдена; включи From Scratch или выбери другой профиль")
            logger?.error("TRAIN", sessionTicks, "profile model not found: $models")
            return
        }

        val wasRecording = collector.isRunning
        if (wasRecording) {
            collector.stop()
        }

        ChatUtil.info(
            "PvpTrainer: обучение запущено (${profile.displayName}, $epochCount эпох, сессий=${sessionCount()})..."
        )
        logger?.event(
            "TRAIN_START",
            sessionTicks,
            "profile=${profile.directoryName}, epochs=$epochCount, continue=$continueTraining, sessions=${sessionCount()}"
        )

        trainer.trainAsync(sessions, models, MODEL_NAME, continueTraining, epochCount, ::reportTrainingMessage)
    }

    private fun reportTrainingMessage(message: String) {
        mc.execute {
            val display = message.replaceFirst("^Neuro:".toRegex(), "PvpTrainer:")
            ChatUtil.info(display)
            logger?.event("TRAIN", sessionTicks, message)

            if (message.startsWith("Neuro: модель сохранена")) {
                runtime.configure(modelDirectory(), MODEL_NAME)
                runtime.reloadAsync(::reportRuntimeMessage)
            }
        }
    }

    private fun reloadProfileModel() {
        if (mode != TrainerMode.TRAINING && mode != TrainerMode.FINETUNE) {
            ChatUtil.warn("PvpTrainer: загрузка модели доступна в режимах Training и Finetune")
            return
        }
        runtime.configure(modelDirectory(), MODEL_NAME)
        runtime.reloadAsync(::reportRuntimeMessage)
    }

    private fun reportRuntimeMessage(message: String) {
        mc.execute {
            ChatUtil.info("PvpTrainer: $message")
            logger?.event("MODEL", sessionTicks, message)
        }
    }

    private fun printLatestLog() {
        val directory = logDirectory()
        if (!Files.isDirectory(directory)) {
            ChatUtil.warn("PvpTrainer: папка журналов не найдена: $directory")
            return
        }

        val logFiles = Files.list(directory).use { stream ->
            stream.filter { path -> path.fileName.toString().endsWith(".txt") }.toList()
        }
        val latest = logFiles.maxByOrNull { path -> Files.getLastModifiedTime(path).toMillis() }
        if (latest == null) {
            ChatUtil.warn("PvpTrainer: журналов ещё нет")
            return
        }

        val lines = readLastLines(latest, 40)
        ChatUtil.info("PvpTrainer: последние строки из ${latest.fileName}:")
        lines.forEach(ChatUtil::raw)
    }

    private fun readLastLines(file: java.nio.file.Path, count: Int): List<String> {
        val queue = ArrayDeque<String>(count)
        Files.newBufferedReader(file, Charsets.UTF_8).use { reader ->
            while (true) {
                val line = reader.readLine() ?: break
                if (queue.size == count) {
                    queue.removeFirst()
                }
                queue.addLast(line)
            }
        }
        return queue.toList()
    }

    private fun copyMainHandItem() {
        if (!inGame) {
            ChatUtil.warn("PvpTrainer: войди в мир перед копированием предмета")
            return
        }
        if (singleplayerOnly && !mc.hasSingleplayerServer()) {
            ChatUtil.warn("PvpTrainer: копирование доступно только в одиночном мире")
            return
        }

        safeRun {
            val file = PvpItemSnapshot.save(player.mainHandItem, itemDirectory())
            if (file == null) {
                ChatUtil.warn("PvpTrainer: основная рука пуста")
                logger?.event("ITEM_COPY", sessionTicks, "result=empty_hand")
                return@safeRun
            }

            ChatUtil.success("PvpTrainer: предмет сохранён в $file")
            logger?.event("ITEM_COPY", sessionTicks, "result=saved,file=$file")
        }
    }

    private fun failSession(message: String) {
        runtimeState = RuntimeState.ERROR
        lastError = message
        ChatUtil.error("PvpTrainer: $message")
        logger?.error("SESSION", sessionTicks, message)
    }

    private fun sessionCount(): Long {
        val directory = sessionDirectory()
        if (!Files.isDirectory(directory)) return 0L
        return Files.list(directory).use { stream ->
            stream.filter { path -> path.fileName.toString().endsWith(".csv") }.count()
        }
    }

    private fun sessionDirectory(): java.nio.file.Path =
        gamePath(SESSION_ROOT, profile.directoryName)

    private fun modelDirectory(): java.nio.file.Path =
        gamePath(MODEL_ROOT, profile.directoryName)

    private fun logDirectory(): java.nio.file.Path = gamePath(LOG_ROOT)

    private fun itemDirectory(): java.nio.file.Path = gamePath(ITEM_ROOT)

    private fun gamePath(vararg children: String): java.nio.file.Path =
        Paths.get(mc.gameDirectory.absolutePath, *children)

}
