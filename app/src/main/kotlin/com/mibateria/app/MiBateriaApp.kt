package com.mibateria.app

import android.app.Application
import com.mibateria.app.ble.BleBmsClient
import com.mibateria.app.ble.DemoBmsClient
import com.mibateria.app.data.HistoryStore
import com.mibateria.app.data.SettingsStore

/** Process-wide singletons. The BLE link must outlive any single Activity or ViewModel. */
class MiBateriaApp : Application() {
    val bleClient: BleBmsClient by lazy { BleBmsClient(this) }
    val demoClient: DemoBmsClient by lazy { DemoBmsClient() }
    val history = HistoryStore()
    val settings: SettingsStore by lazy { SettingsStore(this) }
}
