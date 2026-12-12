package com.quaytaphoa.app.app

import android.app.Application

class QuayTapHoaApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        // Billing/LAN/print are lazy: only the offline POS path loads at startup.
        container.refreshBilling()
    }
}
