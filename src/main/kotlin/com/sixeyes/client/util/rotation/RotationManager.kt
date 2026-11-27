package com.sixeyes.client.util.rotation

import com.sixeyes.client.extensions.inGame
import com.sixeyes.client.extensions.mc
import com.sixeyes.client.listener.Listener
import net.minecraft.client.player.ClientInput
import net.minecraft.client.player.LocalPlayer
import net.minecraft.util.Mth
import kotlin.math.hypot

object RotationManager : Listener() {
    private const val RETURN_MIN_DEG = 2.0f
    private const val RETURN_RETARGET_DEG = 6.0f

    var currentRotation: Rotation? = null
        private set
    var previousRotation: Rotation? = null
        private set

    var activeMoveFix: MoveFixMode = MoveFixMode.SILENT
        private set
    var applyGcd: Boolean = true
        private set
    var returnSpeed: Float = 55.0f
        private set

    private var keepTicks: Int = 0
    private var updatedThisTick: Boolean = false

    private var savedYaw: Float = 0.0f
    private var savedPitch: Float = 0.0f
    private var packetRotationApplied: Boolean = false

    private var activePath: LegitPath? = null
    private var pathIsReturn: Boolean = false
    private var pathHoldTicks: Int = 0
    private var pathClientLook: Boolean = false
    private var pathMoveFix: MoveFixMode = MoveFixMode.SILENT
    private var pathGcd: Boolean = true
    private var pathConfig: TurnConfig? = null

    override fun init() {
    }

    fun isActive(): Boolean = inGame && currentRotation != null

    fun hasActivePath(): Boolean = activePath != null

    /** True once the active turn has reached its settled aim. */
    fun isPathSettled(): Boolean = activePath?.isSettled == true

    fun getActivePath(): LegitPath? = activePath

    fun getServerRotation(): Rotation {
        return currentRotation ?: mc.player?.let { Rotation(it.yRot, it.xRot) } ?: Rotation(0.0f, 0.0f)
    }

    fun getPreviousServerRotation(): Rotation {
        return previousRotation ?: getServerRotation()
    }

    fun angleToServerRotation(target: Rotation): Float = getServerRotation().angleTo(target)

    /**
     * Replaces an instant snap with a planned human turn towards [target]:
     * reaction delay, curved ballistic motion, overshoot and tremor, emitted
     * tick by tick. [postPathHoldTicks] keeps the settled aim before the camera
     * is returned; when the turn ends the manager either holds or plans a
     * matching return path instead of a constant-speed linear return.
     */
    fun submitPath(
        target: Rotation,
        moveFix: MoveFixMode = MoveFixMode.SILENT,
        gcd: Boolean = true,
        postPathHoldTicks: Int = 2,
        clientLook: Boolean = false,
        config: TurnConfig? = null,
        seed: Long = System.nanoTime()
    ): LegitPath {
        val effConfig = config ?: TurnConfig(gcd = if (gcd) GCDUtil.getGCD() else 0.0f)
        val player = mc.player
        if (!inGame || player == null) {
            return HumanTurnPlanner(effConfig).plan(target, target, seed)
        }

        val from = currentRotation ?: Rotation(player.yRot, player.xRot)
        val path = HumanTurnPlanner(effConfig).plan(from, target, seed)

        activePath = path
        pathIsReturn = false
        pathHoldTicks = postPathHoldTicks
        pathClientLook = clientLook
        pathMoveFix = moveFix
        pathGcd = gcd
        pathConfig = effConfig
        return path
    }

    /**
     * Shifts the target of the active turn as a corrective sub-movement, without
     * a fresh reaction delay. Replans only when the target drifted further than
     * [thresholdDeg] from the planned one.
     */
    fun retargetPath(target: Rotation, thresholdDeg: Float = 4.0f): Boolean {
        val path = activePath ?: return false
        if (pathIsReturn) return false
        if (!path.isFinished && path.target.angleTo(target) <= thresholdDeg) return true

        val from = currentRotation ?: getServerRotation()
        val base = pathConfig ?: TurnConfig(gcd = if (pathGcd) GCDUtil.getGCD() else 0.0f)
        val tracking = base.copy(reactionMinTicks = 0, reactionMaxTicks = 0)
        activePath = HumanTurnPlanner(tracking).plan(from, target, System.nanoTime())
        pathConfig = tracking
        return true
    }

    fun cancelPath() {
        activePath = null
        pathIsReturn = false
        pathHoldTicks = 0
        pathClientLook = false
    }

    fun setRotation(
        rotation: Rotation,
        moveFix: MoveFixMode = MoveFixMode.SILENT,
        gcd: Boolean = true,
        keepTicks: Int = 1,
        returnSpeed: Float = 55.0f,
        clientLook: Boolean = false
    ) {
        if (!inGame) return
        val localPlayer = mc.player ?: return

        cancelPath()

        val basePrev = currentRotation ?: Rotation(localPlayer.yRot, localPlayer.xRot)
        val normalized = rotation.normalizeTo(basePrev)
        val finalRot = if (gcd) GCDUtil.applyGCD(normalized, basePrev) else normalized.clamped()

        this.previousRotation = basePrev
        this.currentRotation = finalRot
        this.activeMoveFix = moveFix
        this.applyGcd = gcd
        this.keepTicks = keepTicks
        this.returnSpeed = returnSpeed
        this.updatedThisTick = true

        if (clientLook) {
            localPlayer.yRot = finalRot.yaw
            localPlayer.xRot = finalRot.pitch
        }
    }

    fun resetImmediate() {
        cancelPath()
        currentRotation = null
        previousRotation = null
        keepTicks = 0
        updatedThisTick = false
        MoveFixProcessor.reset()
    }

    fun onPreUpdate() {
        if (!inGame) {
            resetImmediate()
            return
        }
        val localPlayer = mc.player ?: run {
            resetImmediate()
            return
        }
        previousRotation = currentRotation ?: Rotation(localPlayer.yRot, localPlayer.xRot)
        updatedThisTick = false
    }

    fun onPostUpdate() {
        if (!inGame) {
            resetImmediate()
            return
        }
        val localPlayer = mc.player ?: run {
            resetImmediate()
            return
        }

        if (activePath != null) {
            if (updatedThisTick) {
                // A module replaced the turn this tick; the path is stale.
                cancelPath()
            } else {
                advancePath(localPlayer)
                return
            }
        }

        val current = currentRotation ?: return
        if (updatedThisTick) return

        if (keepTicks > 0) {
            keepTicks--
            return
        }

        val cameraRot = Rotation(localPlayer.yRot, localPlayer.xRot).normalizeTo(current)
        val dYaw = Mth.wrapDegrees(cameraRot.yaw - current.yaw)
        val dPitch = cameraRot.pitch - current.pitch
        val dist = hypot(dYaw, dPitch)

        if (dist <= 1.2f || returnSpeed >= 180.0f) {
            resetImmediate()
            return
        }

        val stepFactor = (returnSpeed / dist).coerceIn(0.0f, 1.0f)
        val stepped = Rotation(
            current.yaw + dYaw * stepFactor,
            (current.pitch + dPitch * stepFactor).coerceIn(-90.0f, 90.0f)
        )
        val finalRot = if (applyGcd) GCDUtil.applyGCD(stepped, current) else stepped

        if (finalRot.angleTo(cameraRot) <= 1.2f) {
            resetImmediate()
        } else {
            currentRotation = finalRot
        }
    }

    private fun advancePath(localPlayer: LocalPlayer) {
        var path = activePath ?: return

        if (pathIsReturn && !path.isFinished) {
            val camera = Rotation(localPlayer.yRot, localPlayer.xRot)
            if (camera.angleTo(path.target) > RETURN_RETARGET_DEG) {
                planReturnPath(currentRotation ?: camera, camera)
                path = activePath ?: return
            }
        }

        if (!path.isFinished) {
            val step = path.poll() ?: return
            val base = currentRotation ?: step
            previousRotation = base
            val normalized = step.normalizeTo(base)

            currentRotation = normalized
            activeMoveFix = pathMoveFix
            applyGcd = pathGcd
            updatedThisTick = true

            if (pathClientLook) {
                localPlayer.yRot = normalized.yaw
                localPlayer.xRot = normalized.pitch
            }
            return
        }

        if (pathHoldTicks > 0) {
            pathHoldTicks--
            return
        }

        if (pathIsReturn) {
            resetImmediate()
            return
        }

        val camera = Rotation(localPlayer.yRot, localPlayer.xRot)
        val current = currentRotation
        if (current != null && current.angleTo(camera) > RETURN_MIN_DEG) {
            planReturnPath(current, camera)
        } else {
            resetImmediate()
        }
    }

    private fun planReturnPath(from: Rotation, to: Rotation) {
        val base = pathConfig ?: TurnConfig(gcd = GCDUtil.getGCD())
        val returnConfig = base.copy(
            speedFactor = base.speedFactor * 1.7f,
            overshootChance = 0.25f,
            reactionMinTicks = 1,
            reactionMaxTicks = 2,
            settleTicks = 2,
            tremorAmplitudeDeg = base.tremorAmplitudeDeg * 0.7f
        )
        activePath = HumanTurnPlanner(returnConfig).plan(from, to, System.nanoTime())
        pathIsReturn = true
        pathClientLook = false
        pathHoldTicks = 0
    }

    fun onInputUpdate(input: ClientInput) {
        if (!isActive()) return
        val rot = currentRotation ?: return
        val p = mc.player ?: return
        MoveFixProcessor.applyMoveFix(input, activeMoveFix, rot.yaw, p.yRot)
    }

    fun getMovementYaw(defaultYaw: Float): Float {
        if (!isActive()) return defaultYaw
        if (activeMoveFix == MoveFixMode.OFF) return defaultYaw
        return currentRotation?.yaw ?: defaultYaw
    }

    fun onPreSendChanges(localPlayer: LocalPlayer) {
        val rot = currentRotation ?: return
        savedYaw = localPlayer.yRot
        savedPitch = localPlayer.xRot
        localPlayer.yRot = rot.yaw
        localPlayer.xRot = rot.pitch
        packetRotationApplied = true
    }

    fun onPostSendChanges(localPlayer: LocalPlayer) {
        if (!packetRotationApplied) return
        localPlayer.yRot = savedYaw
        localPlayer.xRot = savedPitch
        packetRotationApplied = false
    }
}
