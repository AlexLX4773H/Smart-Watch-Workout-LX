package com.reppulse.wear.sensor

/**
 * Exponential moving average (EMA) low-pass filter to strip high-frequency wrist tremor
 * and gym vibration noise across all 6 IMU axes.
 */
class LowPassFilter(
    private val alpha: Float = 0.25f,
) {
    private var initialized = false
    private var ax = 0f
    private var ay = 0f
    private var az = 0f
    private var gx = 0f
    private var gy = 0f
    private var gz = 0f

    init {
        require(alpha in 0.01f..1.0f) { "alpha must be in (0.01, 1.0], got $alpha" }
    }

    fun filter(sample: SensorSample): SensorSample {
        if (!initialized) {
            ax = sample.ax
            ay = sample.ay
            az = sample.az
            gx = sample.gx
            gy = sample.gy
            gz = sample.gz
            initialized = true
        } else {
            val inv = 1f - alpha
            ax = alpha * sample.ax + inv * ax
            ay = alpha * sample.ay + inv * ay
            az = alpha * sample.az + inv * az
            gx = alpha * sample.gx + inv * gx
            gy = alpha * sample.gy + inv * gy
            gz = alpha * sample.gz + inv * gz
        }
        return sample.copy(
            ax = ax,
            ay = ay,
            az = az,
            gx = gx,
            gy = gy,
            gz = gz,
        )
    }

    fun reset() {
        initialized = false
        ax = 0f
        ay = 0f
        az = 0f
        gx = 0f
        gy = 0f
        gz = 0f
    }
}
