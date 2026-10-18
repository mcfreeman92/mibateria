package com.mibateria.app

import android.app.Application
import com.mibateria.app.ble.BleBmsClient
import com.mibateria.app.ble.DemoBmsClient
import com.mibateria.app.data.AlertStore
import com.mibateria.app.data.HistoryStore
import com.mibateria.app.data.SettingsStore
import com.mibateria.app.notify.Notifier

/**
 * Process-wide singletons. The BLE link, history recording and alert checks must outlive any single
 * Activity or ViewModel, so they live here and in [BatteryHub].
 */
class MiBateriaApp : Application() {
    val settings: SettingsStore by lazy { SettingsStore(this) }
    val alertStore: AlertStore by lazy { AlertStore(this) }
    val history = HistoryStore()
    val notifier: Notifier by lazy { Notifier(this) }
    val bleClient: BleBmsClient by lazy { BleBmsClient(this) }
    val demoClient: DemoBmsClient by lazy { DemoBmsClient() }
    val hub: BatteryHub by lazy { BatteryHub(this) }

    override fun onCreate() {
        super.onCreate()
        notifier.createChannels()
        hub.start()
    }
}
