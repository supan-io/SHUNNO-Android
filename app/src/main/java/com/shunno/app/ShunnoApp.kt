package com.shunno.app

import android.app.Application

class ShunnoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        ThemeManager.applySavedTheme(this)
    }
}
