package com.wakestop.service

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.net.Uri
import android.os.*
import com.wakestop.R

/** Service-owned audio: closing or rotating the UI must not silence the alarm. */
class AlarmOutput(private val context: Context) {
    private var player: MediaPlayer? = null
    private var vibrator: Vibrator? = null
    val active: Boolean get() = player != null

    fun start(custom: String?) {
        if (active) return
        val sounds = listOfNotNull(custom?.let(Uri::parse),
            RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
            Uri.parse("android.resource://${context.packageName}/${R.raw.wakeup}"))
        fun play(index: Int) {
            if (index >= sounds.size) return
            val p = MediaPlayer()
            player = p
            try {
                p.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                p.setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK)
                p.isLooping = true
                p.setOnErrorListener { mp, _, _ ->
                    if (player === mp) { player = null; mp.release(); play(index + 1) }
                    true
                }
                p.setOnPreparedListener { if (player === it) it.start() }
                p.setDataSource(context, sounds[index])
                p.prepareAsync()
            } catch (_: Exception) {
                p.release(); player = null; play(index + 1)
            }
        }
        play(0)
        vibrator = if (Build.VERSION.SDK_INT >= 31) {
            context.getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        }
        vibrator?.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 800, 400, 800, 400), 0))
    }
    fun stop() {
        val old = player; player = null
        runCatching { old?.release() }
        vibrator?.cancel(); vibrator = null
    }
}
