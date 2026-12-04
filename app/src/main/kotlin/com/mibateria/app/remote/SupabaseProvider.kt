package com.mibateria.app.remote

import com.mibateria.app.BuildConfig
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.FlowType
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.realtime.Realtime

object SupabaseProvider {
    const val LINK_SCHEME = "mibateria"
    const val LINK_HOST = "auth"
    const val RECOVERY_PATH = "/recovery"
    const val RECOVERY_REDIRECT = "$LINK_SCHEME://$LINK_HOST$RECOVERY_PATH"

    /** Null when the app was built without Supabase settings: it still works fully over Bluetooth. */
    fun create(): SupabaseClient? {
        if (BuildConfig.SUPABASE_URL.isBlank() || BuildConfig.SUPABASE_PUBLISHABLE_KEY.isBlank()) return null
        return createSupabaseClient(BuildConfig.SUPABASE_URL, BuildConfig.SUPABASE_PUBLISHABLE_KEY) {
            install(Auth) {
                flowType = FlowType.PKCE
                scheme = LINK_SCHEME
                host = LINK_HOST
                // By default the library pauses the session in the background, which would kill the
                // repeater as soon as the screen goes off.
                enableLifecycleCallbacks = false
            }
            install(Postgrest)
            install(Realtime)
        }
    }
}
