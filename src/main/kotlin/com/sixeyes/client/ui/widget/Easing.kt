package com.sixeyes.client.ui.widget

enum class Easing(val function: (Double) -> Double) {
    LINEAR({ x -> x }),
    SIGMOID({ x -> 1.0 / (1.0 + Math.exp(-x)) }),

    QUAD_IN({ x -> x * x }),
    QUAD_OUT({ x -> x * (2.0 - x) }),
    QUAD_BOTH({ x -> if (x < 0.5) 2.0 * x * x else -1.0 + (4.0 - 2.0 * x) * x }),

    CUBIC_IN({ x -> x * x * x }),
    CUBIC_OUT({ x -> val t = x - 1.0; t * t * t + 1.0 }),
    CUBIC_BOTH({ x -> if (x < 0.5) 4.0 * x * x * x else { val t = 2.0 * x - 2.0; (x - 1.0) * t * t + 1.0 } }),

    QUART_IN({ x -> x * x * x * x }),
    QUART_OUT({ x -> val t = x - 1.0; 1.0 - t * t * t * t }),
    QUART_BOTH({ x -> if (x < 0.5) 8.0 * x * x * x * x else { val t = x - 1.0; 1.0 - 8.0 * t * t * t * t } }),

    SINE_IN({ x -> 1.0 - Math.cos(x * Math.PI / 2.0) }),
    SINE_OUT({ x -> Math.sin(x * Math.PI / 2.0) }),
    SINE_BOTH({ x -> (1.0 - Math.cos(Math.PI * x)) / 2.0 });

    fun apply(x: Double): Double = function(x.coerceIn(0.0, 1.0))
    fun apply(x: Float): Float = function(x.toDouble().coerceIn(0.0, 1.0)).toFloat()
}
