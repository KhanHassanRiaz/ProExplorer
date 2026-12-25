package com.accessiblemap.sensors

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.view.Surface
import android.view.WindowManager
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * Direction the top of the phone points to (degrees, 0 = north, clockwise).
 * Used to turn bearings into clock positions: "12 o'clock" = straight ahead.
 */
object Compass : SensorEventListener {
    @Volatile var heading: Double? = null
        private set
    private var users = 0
    private var sm: SensorManager? = null
    private var wm: WindowManager? = null
    private val rot = FloatArray(9)
    private val orient = FloatArray(3)
    private var sx = 0.0
    private var sy = 0.0

    val available: Boolean get() = sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) != null

    fun start(context: Context) {
        if (users++ > 0) return
        val app = context.applicationContext
        sm = app.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        wm = app.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val s = sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) ?: return
        sm?.registerListener(this, s, SensorManager.SENSOR_DELAY_UI)
    }

    fun stop() {
        if (--users > 0) return
        users = 0
        sm?.unregisterListener(this)
        heading = null
    }

    override fun onSensorChanged(e: SensorEvent) {
        SensorManager.getRotationMatrixFromVector(rot, e.values)
        SensorManager.getOrientation(rot, orient)
        var deg = Math.toDegrees(orient[0].toDouble())
        @Suppress("DEPRECATION")
        deg += when (wm?.defaultDisplay?.rotation) {
            Surface.ROTATION_90 -> 90.0
            Surface.ROTATION_180 -> 180.0
            Surface.ROTATION_270 -> 270.0
            else -> 0.0
        }
        // smooth on the unit circle so 359 -> 1 does not jump
        val r = Math.toRadians(deg)
        sx = sx * 0.8 + cos(r) * 0.2
        sy = sy * 0.8 + sin(r) * 0.2
        heading = (Math.toDegrees(atan2(sy, sx)) + 360) % 360
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
}
