package com.ankit.cardvault

import android.app.Application
import com.ankit.cardvault.ui.ThemeMode

class CardVaultApp : Application() {
    override fun onCreate() {
        super.onCreate()
        ThemeMode.apply(this)
    }
}
