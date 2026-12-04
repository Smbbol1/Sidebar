package com.example.smartedgesidebar

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Solo se instancia y registra dinámicamente desde SidebarService. */
class ScreenOnReceiver(
    private val onScreenOn: () -> Unit
) : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == Intent.ACTION_SCREEN_ON) {
            onScreenOn()
        }
    }
}
