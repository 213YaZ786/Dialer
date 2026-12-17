/*
 * Copyright (C) 2009 The Android Open Source Project
 * Copyright (C) 2023 The LineageOS Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.yaz.dialer.core.call

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.os.Handler
import android.os.Looper
import android.os.Message
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * This class is used to listen to the accelerometer to monitor the orientation of the phone. The
 * client of this class is notified when the orientation changes between horizontal and vertical.
 *
 * LineageOS InCallUI's AccelerometerListener, as it is (Apache-2.0).
 * https://raw.githubusercontent.com/LineageOS/android_packages_apps_Dialer/lineage-23.0/java/com/android/incallui/AccelerometerListener.java#AccelerometerListener
 * not ported: TAG, DEBUG, VDEBUG and their LogUtil.d lines (the app logs nothing of a call)
 * not ported: SensorEventListener (the model's anonymous class: Kotlin's object expression sensorListener below)
 */
class AccelerometerListener(context: Context) {

    private val sensorManager: SensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
    private val sensor: Sensor? = sensorManager.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)

    // mOrientation is the orientation value most recently reported to the client.
    private var orientation = 0

    // mPendingOrientation is the latest orientation computed based on the sensor value.
    // This is sent to the client after a rebounce delay, at which point it is copied to
    // mOrientation.
    private var pendingOrientation = 0
    private var listener: OrientationListener? = null

    internal val handler: Handler = object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(msg: Message) {
            when (msg.what) {
                ORIENTATION_CHANGED -> synchronized(this) {
                    orientation = pendingOrientation
                    listener?.orientationChanged(orientation)
                }
            }
        }
    }

    internal val sensorListener: SensorEventListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            onSensorEvent(event.values[0].toDouble(), event.values[1].toDouble(), event.values[2].toDouble())
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {
            // ignore
        }
    }

    fun setListener(listener: OrientationListener?) {
        this.listener = listener
    }

    fun enable(enable: Boolean) {
        synchronized(this) {
            if (enable) {
                orientation = ORIENTATION_UNKNOWN
                pendingOrientation = ORIENTATION_UNKNOWN
                sensorManager.registerListener(sensorListener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
            } else {
                sensorManager.unregisterListener(sensorListener)
                handler.removeMessages(ORIENTATION_CHANGED)
            }
        }
    }

    private fun setOrientation(orientation: Int) {
        synchronized(this) {
            if (pendingOrientation == orientation) {
                // Pending orientation has not changed, so do nothing.
                return
            }

            // Cancel any pending messages.
            // We will either start a new timer or cancel alltogether
            // if the orientation has not changed.
            handler.removeMessages(ORIENTATION_CHANGED)

            if (this.orientation != orientation) {
                // Set timer to send an event if the orientation has changed since its
                // previously reported value.
                pendingOrientation = orientation
                val m = handler.obtainMessage(ORIENTATION_CHANGED)
                // set delay to our debounce timeout
                val delay = if (orientation == ORIENTATION_VERTICAL) VERTICAL_DEBOUNCE else HORIZONTAL_DEBOUNCE
                handler.sendMessageDelayed(m, delay.toLong())
            } else {
                // no message is pending
                pendingOrientation = ORIENTATION_UNKNOWN
            }
        }
    }

    internal fun onSensorEvent(x: Double, y: Double, z: Double) {
        // If some values are exactly zero, then likely the sensor is not powered up yet.
        // ignore these events to avoid false horizontal positives.
        if (x == 0.0 || y == 0.0 || z == 0.0) {
            return
        }

        // magnitude of the acceleration vector projected onto XY plane
        val xy = hypot(x, y)
        // compute the vertical angle
        var angle = atan2(xy, z)
        // convert to degrees
        angle = angle * 180.0 / Math.PI
        val orientation = if (angle > VERTICAL_ANGLE) ORIENTATION_VERTICAL else ORIENTATION_HORIZONTAL
        setOrientation(orientation)
    }

    fun interface OrientationListener {
        fun orientationChanged(orientation: Int)
    }

    companion object {
        // Device orientation
        const val ORIENTATION_UNKNOWN = 0
        const val ORIENTATION_VERTICAL = 1
        const val ORIENTATION_HORIZONTAL = 2
        private const val ORIENTATION_CHANGED = 1234
        private const val VERTICAL_DEBOUNCE = 100
        private const val HORIZONTAL_DEBOUNCE = 500
        private const val VERTICAL_ANGLE = 50.0
    }
}
