package com.sixeyes.client.ui.widget

class AnimationUtil {
    private var start: Long = 0L
    var duration: Long = 0L
    var fromValue: Double = 0.0
        private set
    var toValue: Double = 0.0
        private set
    var value: Double = 0.0
    var easing: Easing = Easing.LINEAR

    fun run(valueTo: Float, duration: Long, easing: Easing): AnimationUtil =
        run(valueTo.toDouble(), duration, easing, false)

    fun run(valueTo: Double, duration: Long, easing: Easing): AnimationUtil =
        run(valueTo, duration, easing, false)

    fun setImmediate(v: Double) {
        fromValue = v
        toValue = v
        value = v
        start = 0L
    }

    fun run(valueTo: Double, duration: Long, easing: Easing, safe: Boolean): AnimationUtil {
        if (!check(safe, valueTo)) {
            this.easing = easing
            this.duration = duration
            this.start = System.currentTimeMillis()
            this.fromValue = value
            this.toValue = valueTo
        }
        return this
    }

    fun update(): Boolean {
        val alive = isAlive()
        if (alive) {
            val part = easing.apply(calculatePart())
            value = fromValue + (toValue - fromValue) * part
        } else {
            start = 0L
            value = toValue
        }
        return alive
    }

    fun isAlive(): Boolean = !isFinished()

    fun isFinished(): Boolean = calculatePart() >= 1.0

    private fun calculatePart(): Double {
        if (duration <= 0L) return 1.0
        return (System.currentTimeMillis() - start) / duration.toDouble()
    }

    private fun check(safe: Boolean, valueTo: Double): Boolean {
        return safe && isAlive() && (valueTo == fromValue || valueTo == toValue || valueTo == value)
    }
}
