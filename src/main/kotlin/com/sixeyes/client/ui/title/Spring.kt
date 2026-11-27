package com.sixeyes.client.ui.title

class Spring(
    initial: Double,
    response: Double,
    dampingFraction: Double
) {
    private var value: Double = initial
    private var target: Double = initial
    private var velocity: Double = 0.0
    private var stiffness: Double = 0.0
    private var damping: Double = 0.0
    private var accumulator: Double = 0.0
    private var lastNanos: Long = System.nanoTime()

    init {
        configure(response, dampingFraction)
    }

    fun configure(response: Double, dampingFraction: Double): Spring {
        val omega = (Math.PI * 2) / maxOf(response, 0.01)
        this.stiffness = omega * omega
        this.damping = 2.0 * dampingFraction * omega
        return this
    }

    fun setTarget(target: Double): Spring {
        update()
        this.target = target
        return this
    }

    fun snap(value: Double) {
        update()
        this.value = value
        this.target = value
        this.velocity = 0.0
    }

    fun push(speed: Double) {
        update()
        this.velocity += speed
    }

    fun get(): Double {
        update()
        return this.value
    }

    fun getFloat(): Float = get().toFloat()

    fun velocity(): Double {
        update()
        return this.velocity
    }

    fun target(): Double = this.target

    private fun update() {
        val now = System.nanoTime()
        val dt = (now - this.lastNanos) / 1.0e9
        this.accumulator += minOf(dt, 0.1)
        this.lastNanos = now

        val step = 0.004166666666666667
        while (this.accumulator >= step) {
            val force = -this.stiffness * (this.value - this.target) - this.damping * this.velocity
            this.velocity += force * step
            this.value += this.velocity * step
            this.accumulator -= step
        }
    }
}
