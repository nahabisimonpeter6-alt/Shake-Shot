package com.example.shakeshot

import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import java.security.SecureRandom
import android.widget.LinearLayout

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33)
            requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 2)

        val prefs = getSharedPreferences("settings", MODE_PRIVATE)
        // A random private code, made once on each phone
        val code = prefs.getString("code", null) ?: ByteArray(12)
            .also { SecureRandom().nextBytes(it) }
            .joinToString("") { "%02x".format(it) }
        prefs.edit().putString("code", code).apply()
        val server = EditText(this).apply {
            hint = "Server address (https://...)"
            setText(prefs.getString("server", BuildConfig.SERVER))
            setSingleLine()
        }
        fun save() = server.text.toString().trim().trimEnd('/')
            .also { prefs.edit().putString("server", it).apply() }
        val info = TextView(this).apply {
            text = "Your pairing code: $code\nUSB page: http://localhost:3000/#$code"
            setTextIsSelectable(true)
        }
        val share = Button(this).apply { text = "Send my PC link" }
        share.setOnClickListener {
            val base = save().ifBlank { "http://localhost:3000" }
            startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, "$base/#$code"), "Send link"))
        }

        val start = Button(this).apply { text = "Start shake capture" }
        val stop = Button(this).apply { text = "Stop" }
        start.setOnClickListener {
            save()
            val mpm = getSystemService(MediaProjectionManager::class.java)
            val ask = if (Build.VERSION.SDK_INT >= 34)
                mpm.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
            else mpm.createScreenCaptureIntent()
            startActivityForResult(ask, 1)
        }
        stop.setOnClickListener { stopService(Intent(this, ShakeService::class.java)) }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 200, 48, 48)
            addView(server)
            addView(info)
            addView(share)
            addView(start)
            addView(stop)
        })
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 1 && resultCode == RESULT_OK && data != null) {
            startForegroundService(Intent(this, ShakeService::class.java)
                .putExtra("code", resultCode).putExtra("data", data))
            moveTaskToBack(true)
        }
    }
}
