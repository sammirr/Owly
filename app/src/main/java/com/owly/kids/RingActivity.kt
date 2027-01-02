package com.owly.kids

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * "Find device": rings loudly (alarm stream, forced to max) and vibrates even if
 * the phone is on silent, with a full-screen "stop" button. Auto-stops after 60s.
 */
class RingActivity : Activity() {
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    private var prevVolume = -1
    private val handler = Handler(Looper.getMainLooper())
    private val autoStop = Runnable { stopAll(); finish() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Show over the lock screen and wake the device.
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true); setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                    WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                    WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(android.graphics.Color.rgb(6, 12, 10))
            setPadding(56, 56, 56, 56)
        }
        try {
            root.addView(ImageView(this).apply {
                setImageResource(R.drawable.owl)
                layoutParams = LinearLayout.LayoutParams(340, 340)
            })
        } catch (e: Exception) {}
        root.addView(TextView(this).apply {
            text = s("\uD83D\uDD0A Telefonu tap", "\uD83D\uDD0A Find phone")
            setTextColor(android.graphics.Color.WHITE); textSize = 26f
            gravity = Gravity.CENTER; setPadding(0, 28, 0, 8)
        })
        root.addView(TextView(this).apply {
            text = s("Owly bu telefonu axtarır.", "Owly is looking for this phone.")
            setTextColor(android.graphics.Color.rgb(170, 190, 180)); textSize = 15f
            gravity = Gravity.CENTER; setPadding(0, 0, 0, 40)
        })
        root.addView(Button(this).apply {
            text = s("Dayandır", "Stop")
            setOnClickListener { stopAll(); finish() }
        })
        setContentView(root)

        startRinging()
        handler.postDelayed(autoStop, 60_000)
    }

    // singleTask: a repeat ring request is delivered here instead of a new instance.
    // Re-arm the 60s auto-stop, and resume ringing if a previous cycle already stopped.
    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        handler.removeCallbacks(autoStop)
        if (player == null) startRinging()
        handler.postDelayed(autoStop, 60_000)
    }

    private fun startRinging() {
        try {
            val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            prevVolume = am.getStreamVolume(AudioManager.STREAM_ALARM)
            am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
        } catch (e: Exception) {}
        try {
            val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            // Build into a local and only publish to the field after start() succeeds,
            // so a failure during prepare/start releases the local instead of leaking it.
            val mp = MediaPlayer()
            try {
                mp.setDataSource(this@RingActivity, uri)
                mp.setAudioStreamType(AudioManager.STREAM_ALARM)
                mp.isLooping = true
                mp.prepare(); mp.start()
                player = mp
            } catch (e: Exception) {
                try { mp.release() } catch (e2: Exception) {}
            }
        } catch (e: Exception) {}
        try {
            vibrator = getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            val pattern = longArrayOf(0, 600, 400)
            if (Build.VERSION.SDK_INT >= 26) {
                vibrator?.vibrate(VibrationEffect.createWaveform(pattern, 0))
            } else {
                @Suppress("DEPRECATION") vibrator?.vibrate(pattern, 0)
            }
        } catch (e: Exception) {}
    }

    private fun stopAll() {
        handler.removeCallbacks(autoStop)
        try { player?.stop(); player?.release() } catch (e: Exception) {}
        player = null
        try { vibrator?.cancel() } catch (e: Exception) {}
        try {
            if (prevVolume >= 0) {
                val am = getSystemService(Context.AUDIO_SERVICE) as AudioManager
                am.setStreamVolume(AudioManager.STREAM_ALARM, prevVolume, 0)
            }
        } catch (e: Exception) {}
    }

    override fun onDestroy() { stopAll(); super.onDestroy() }
}
