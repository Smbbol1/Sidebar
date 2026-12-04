package com.example.smartedgesidebar

import android.app.Application

class SmartEdgeApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        LaunchableAppsRepository.preload(this)
    }
}
