package com.example.shakeshot

import android.app.*
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.*
import android.hardware.display.DisplayManager
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.*
import android.util.DisplayMetrics
import android.view.Display
import android.widget.Toast
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread
import kotlin.math.sqrt

// USB first (through "adb reverse"), then the internet server
class ShakeService : Service(), SensorEventListener {
    private var projection: MediaProjection? = null
    private var reader: ImageReader? = null
    private var latest: Image? = null
    private var lastShake = 0L
    private val main = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (projection != null) return START_NOT_STICKY
        @Suppress("DEPRECATION")
        val data = intent?.getParcelableExtra<Intent>("data") ?: return START_NOT_STICKY

        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("shake", "Shake capture", NotificationManager.IMPORTANCE_LOW))
        val note = Notification.Builder(this, "shake")
            .setContentTitle("Shake to send a screenshot")
            .setSmallIcon(android.R.drawable.ic_menu_camera).build()
        if (Build.VERSION.SDK_INT >= 29)
            startForeground(1, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        else startForeground(1, note)

        val p = getSystemService(MediaProjectionManager::class.java)
            .getMediaProjection(intent.getIntExtra("code", 0), data)!!
        p.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() = stopSelf()
        }, main)
        projection = p

        val m = DisplayMetrics()
        @Suppress("DEPRECATION")
        getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(m)
        val r = ImageReader.newInstance(m.widthPixels, m.heightPixels, PixelFormat.RGBA_8888, 3)
        r.setOnImageAvailableListener({
            it.acquireLatestImage()?.let { img -> latest?.close(); latest = img }
        }, main)
        reader = r
        p.createVirtualDisplay("shake", m.widthPixels, m.heightPixels, m.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, r.surface, null, main)

        val sm = getSystemService(SensorManager::class.java)
        sm.registerListener(this, sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER),
            SensorManager.SENSOR_DELAY_UI)
        return START_NOT_STICKY
    }

    override fun onSensorChanged(e: SensorEvent) {
        val (x, y, z) = e.values
        val g = sqrt(x * x + y * y + z * z) / SensorManager.GRAVITY_EARTH
        val now = SystemClock.elapsedRealtime()
        if (g > 2.5f && now - lastShake > 2000) { lastShake = now; capture() }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    private fun capture() {
        val img = latest ?: return
        val plane = img.planes[0]
        val wide = Bitmap.createBitmap(plane.rowStride / plane.pixelStride, img.height,
            Bitmap.Config.ARGB_8888)
        wide.copyPixelsFromBuffer(plane.buffer.apply { rewind() })
        val shot = Bitmap.createBitmap(wide, 0, 0, img.width, img.height)
        thread { upload(shot) }
    }

    private fun upload(shot: Bitmap) {
        val bytes = ByteArrayOutputStream().also {
            shot.compress(Bitmap.CompressFormat.JPEG, 90, it)
        }.toByteArray()
        var msg = "Send failed: check the USB link or your internet and server"
        val prefs = getSharedPreferences("settings", MODE_PRIVATE)
        val targets = listOf("http://127.0.0.1:3000" to "USB",
            prefs.getString("server", "")!! to "internet")
        for ((base, name) in targets) {
            if (base.isBlank()) continue
            try {
                val c = URL("$base/upload").openConnection() as HttpURLConnection
                c.requestMethod = "POST"
                c.doOutput = true
                c.connectTimeout = if (name == "USB") 2000 else 15000
                c.readTimeout = 30000
                c.setRequestProperty("x-key", prefs.getString("code", ""))
                c.outputStream.use { it.write(bytes) }
                if (c.responseCode == 200) { msg = "Sent by $name"; break }
                msg = "Server said ${c.responseCode}"
            } catch (e: Exception) {
                // try the next route
            }
        }
        main.post { Toast.makeText(this, msg, Toast.LENGTH_SHORT).show() }
    }

    override fun onDestroy() {
        getSystemService(SensorManager::class.java).unregisterListener(this)
        latest?.close()
        reader?.close()
        projection?.stop()
        super.onDestroy()
    }
}
