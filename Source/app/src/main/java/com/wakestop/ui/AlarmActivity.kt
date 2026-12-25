package com.wakestop.ui

import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import com.wakestop.data.TripStore
import com.wakestop.databinding.ActivityAlarmBinding
import com.wakestop.service.WakeStopTrackingService

/** Display only. The foreground service owns playback and durable alarm state. */
class AlarmActivity : AppCompatActivity() {
    private lateinit var binding: ActivityAlarmBinding
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        binding = ActivityAlarmBinding.inflate(layoutInflater)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(binding.root)
        val baseLeft = binding.root.paddingLeft
        val baseTop = binding.root.paddingTop
        val baseRight = binding.root.paddingRight
        val baseBottom = binding.root.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { view, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout() or WindowInsetsCompat.Type.ime())
            view.setPadding(baseLeft + bars.left, baseTop + bars.top, baseRight + bars.right, baseBottom + bars.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(binding.root)
        if (android.animation.ValueAnimator.areAnimatorsEnabled()) {
            binding.ivAlarmBell.apply {
                rotation = -18f
                animate().rotation(0f).setDuration(480).setInterpolator(android.view.animation.OvershootInterpolator()).start()
            }
        }
        binding.btnDismissAlarm.setOnClickListener { command(WakeStopTrackingService.ACTION_STOP) }
        binding.btnSnoozeAlarm.setOnClickListener { command(WakeStopTrackingService.ACTION_SNOOZE) }
    }
    override fun onResume() {
        super.onResume()
        val store = TripStore(this)
        val target = store.target()
        if (target == null || !store.ringing) { finish(); return }
        binding.tvAlarmStopName.text = "Approaching: ${target.name}"
        binding.tvAlarmSubtext.text = "Your arrival alarm is ringing. Check your position and prepare to get down."
        binding.btnSnoozeAlarm.text = "Snooze 1 minute"
    }
    private fun command(action: String) {
        startService(Intent(this, WakeStopTrackingService::class.java).setAction(action))
        finish()
    }
}
