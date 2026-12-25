package com.wakestop

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate

class WakeyNapApp : Application() {
    override fun onCreate() {
        super.onCreate()
        val mode = getSharedPreferences("theme", MODE_PRIVATE)
            .getInt("mode", AppCompatDelegate.MODE_NIGHT_NO)
        AppCompatDelegate.setDefaultNightMode(mode)
    }
}
