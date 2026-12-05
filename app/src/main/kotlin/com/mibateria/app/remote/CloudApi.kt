package com.mibateria.app.remote

import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.put

/** A battery the signed-in user owns. */
@Serializable
data class OwnBattery(
    val id: String,
    val name: String,
    @SerialName("channel_key") val channelKey: String,
)

/** A battery somebody else shared with the signed-in user. */
@Serializable
data class SharedBattery(
    @SerialName("battery_id") val id: String,
    val name: String,
    @SerialName("channel_key") val channelKey: String,
    @SerialName("owner_name") val ownerName: String = "",
    @SerialName("last_payload") val lastPayload: JsonObject? = null,
    @SerialName("last_seen") val lastSeen: String? = null,
) {
    /** The stored last reading, or null if there is none or it cannot be understood. */
    fun lastReading(): Telemetry? {
        val payload = lastPayload ?: return null
        val slots = payload["slots"] as? JsonArray
        if (slots != null) return TelemetrySlots.decode(slots)
        // Written by a repeater running version 0.9.0 or older.
        return runCatching { json.decodeFromJsonElement<Telemetry>(payload) }.getOrNull()
    }

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}

/** Answer to a repeater's write. [resync] means nothing was stored and a whole reading is needed. */
@Serializable
data class PushResult(val version: Long = 0, val resync: Boolean = false, val viewers: Int = 0)

/** What changed for a viewer. Version 0 means the repeater has not written anything yet. */
@Serializable
data class LiveUpdate(
    val version: Long = 0,
    val full: Boolean = false,
    val mask: Long = 0,
    val values: List<JsonElement> = emptyList(),
    @SerialName("age_ms") val ageMs: Long = 0,
    @SerialName("interval_seconds") val intervalSeconds: Int = RemotePace.MIN_INTERVAL_SECONDS,
)

@Serializable
data class Invite(val token: String, @SerialName("expires_at") val expiresAt: String)

@Serializable
data class Viewer(
    @SerialName("viewer_id") val id: String,
    @SerialName("display_name") val name: String = "",
)

/** The database functions and tables defined in supabase/migrations. */
class CloudApi(private val client: SupabaseClient) {

    suspend fun registerBattery(deviceKey: String, name: String): OwnBattery =
        client.postgrest.rpc(
            "register_battery",
            buildJsonObject {
                put("p_device_key", deviceKey)
                put("p_name", name)
            },
        ).decodeAs()

    /** The repeater writes the changed slots on top of [baseVersion], or a whole reading if it is null. */
    suspend fun pushDelta(batteryId: String, baseVersion: Long?, delta: SlotDelta, intervalSeconds: Int): PushResult =
        client.postgrest.rpc(
            "push_battery_delta",
            buildJsonObject {
                put("p_battery", batteryId)
                put("p_base", baseVersion)
                put("p_mask", delta.mask)
                put("p_values", JsonArray(delta.values))
                put("p_interval", intervalSeconds)
            },
        ).decodeAs()

    /** The slots that changed after [sinceVersion]; 0 asks for the whole reading. */
    suspend fun pullDelta(batteryId: String, sinceVersion: Long): LiveUpdate =
        client.postgrest.rpc(
            "pull_battery_delta",
            buildJsonObject {
                put("p_battery", batteryId)
                put("p_since", sinceVersion)
            },
        ).decodeAs()

    suspend fun createInvite(batteryId: String): Invite =
        client.postgrest.rpc("create_battery_invite", buildJsonObject { put("p_battery", batteryId) }).decodeAs()

    suspend fun redeemInvite(token: String) {
        client.postgrest.rpc("redeem_battery_invite", buildJsonObject { put("p_token", token) })
    }

    /** The owner removes a viewer, or a viewer removes themselves. */
    suspend fun revokeAccess(batteryId: String, viewerId: String) {
        client.postgrest.rpc(
            "revoke_battery_access",
            buildJsonObject {
                put("p_battery", batteryId)
                put("p_viewer", viewerId)
            },
        )
    }

    suspend fun viewers(batteryId: String): List<Viewer> =
        client.postgrest.rpc("list_battery_viewers", buildJsonObject { put("p_battery", batteryId) }).decodeList()

    suspend fun sharedBatteries(): List<SharedBattery> =
        client.postgrest.rpc("list_shared_batteries").decodeList()

    suspend fun ownBatteries(userId: String): List<OwnBattery> =
        client.from("batteries").select { filter { eq("owner_id", userId) } }.decodeList()

    suspend fun saveHistory(batteryId: String, samples: List<HistoryUpload>) {
        client.postgrest.rpc(
            "save_battery_history",
            buildJsonObject {
                put("p_battery", batteryId)
                put("p_samples", Json.encodeToJsonElement(samples))
            },
        )
    }

    /** The last [hours] of stored history, averaged by the database into a chart-sized list. */
    suspend fun history(batteryId: String, hours: Int): List<HistoryPoint> =
        client.postgrest.rpc(
            "get_battery_history",
            buildJsonObject {
                put("p_battery", batteryId)
                put("p_hours", hours)
            },
        ).decodeList()

    suspend fun deleteHistory(batteryId: String) {
        client.from("battery_history").delete { filter { eq("battery_id", batteryId) } }
    }

    suspend fun fetchSettings(userId: String): SettingsRow? =
        client.from("user_settings").select { filter { eq("user_id", userId) } }.decodeSingleOrNull()

    suspend fun saveSettings(row: SettingsRow) {
        client.from("user_settings").upsert(row)
    }
}
