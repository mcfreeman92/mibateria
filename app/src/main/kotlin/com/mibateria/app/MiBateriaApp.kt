package com.mibateria.app

import android.app.Application
import com.mibateria.app.ble.BleBmsClient
import com.mibateria.app.ble.DemoBmsClient
import com.mibateria.app.data.AlertStore
import com.mibateria.app.data.HistoryStore
import com.mibateria.app.data.SettingsStore
import com.mibateria.app.notify.Notifier
import com.mibateria.app.remote.AccountManager
import com.mibateria.app.remote.CloudApi
import com.mibateria.app.remote.CloudHistory
import com.mibateria.app.remote.RemoteBmsClient
import com.mibateria.app.remote.Repeater
import com.mibateria.app.remote.SettingsSync
import com.mibateria.app.remote.SupabaseProvider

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
    private val supabase by lazy { SupabaseProvider.create() }
    val cloud: CloudApi? by lazy { supabase?.let(::CloudApi) }
    val account: AccountManager by lazy { AccountManager(supabase) }
    val repeater: Repeater by lazy { Repeater(this, supabase, cloud) }
    val cloudHistory: CloudHistory by lazy { CloudHistory(this, cloud) }
    val remoteClient: RemoteBmsClient by lazy { RemoteBmsClient(supabase, cloud) }
    val hub: BatteryHub by lazy { BatteryHub(this) }

    override fun onCreate() {
        super.onCreate()
        notifier.createChannels()
        hub.start()
        account.start()
        repeater.start()
        cloudHistory.start()
        SettingsSync(this, cloud).start()
    }
}
