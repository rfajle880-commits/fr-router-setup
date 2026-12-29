package com.frroutersetup.admin

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import org.json.JSONArray
import org.json.JSONObject

data class RouterEntry(
    val id: String,
    val name: String,
    val baseUrl: String,
    val sshHost: String = "",
    val apiToken: String,
    val wgIp: String = "",
    val isHub: Boolean = false,
    val hubPublicEndpoint: String = "",
    val hubPublicKey: String = ""
)

data class WgAdminProfile(
    val privateKey: String = "",
    val publicKey: String = "",
    val assignedIpCidr: String = "10.8.0.2/24",
    val hubPublicKey: String = "",
    val hubEndpoint: String = ""
)

data class WgPeerRecord(
    val label: String,
    val type: String, // "router" or "admin_phone"
    val publicKey: String,
    val ipCidr: String
)

class SecureStore(context: Context) {
    private val prefs: SharedPreferences = runCatching {
        val masterKey = MasterKey.Builder(context)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        EncryptedSharedPreferences.create(
            context,
            "fr_admin_secure_prefs",
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }.getOrElse {
        context.getSharedPreferences("fr_admin_fallback_prefs", Context.MODE_PRIVATE)
    }

    fun getRouters(): List<RouterEntry> {
        val raw = prefs.getString("routers", "[]") ?: "[]"
        val arr = runCatching { JSONArray(raw) }.getOrElse { JSONArray() }
        val list = mutableListOf<RouterEntry>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            list.add(
                RouterEntry(
                    id = o.optString("id"),
                    name = o.optString("name"),
                    baseUrl = o.optString("baseUrl"),
                    sshHost = o.optString("sshHost"),
                    apiToken = o.optString("apiToken"),
                    wgIp = o.optString("wgIp"),
                    isHub = o.optBoolean("isHub", false),
                    hubPublicEndpoint = o.optString("hubPublicEndpoint"),
                    hubPublicKey = o.optString("hubPublicKey")
                )
            )
        }
        return list
    }

    fun saveRouters(list: List<RouterEntry>) {
        val arr = JSONArray()
        list.forEach { r ->
            arr.put(
                JSONObject()
                    .put("id", r.id)
                    .put("name", r.name)
                    .put("baseUrl", r.baseUrl)
                    .put("sshHost", r.sshHost)
                    .put("apiToken", r.apiToken)
                    .put("wgIp", r.wgIp)
                    .put("isHub", r.isHub)
                    .put("hubPublicEndpoint", r.hubPublicEndpoint)
                    .put("hubPublicKey", r.hubPublicKey)
            )
        }
        prefs.edit().putString("routers", arr.toString()).apply()
    }

    fun upsertRouter(entry: RouterEntry) {
        val current = getRouters().toMutableList()
        val idx = current.indexOfFirst { it.id == entry.id || it.baseUrl == entry.baseUrl }
        if (idx >= 0) current[idx] = entry else current.add(entry)
        saveRouters(current)
    }

    fun deleteRouter(id: String) {
        saveRouters(getRouters().filterNot { it.id == id })
    }

    fun getWgAdminProfile(): WgAdminProfile? {
        val raw = prefs.getString("wg_admin_profile", null) ?: return null
        val o = runCatching { JSONObject(raw) }.getOrNull() ?: return null
        return WgAdminProfile(
            privateKey = o.optString("privateKey"),
            publicKey = o.optString("publicKey"),
            assignedIpCidr = o.optString("assignedIpCidr", "10.8.0.2/24"),
            hubPublicKey = o.optString("hubPublicKey"),
            hubEndpoint = o.optString("hubEndpoint")
        )
    }

    fun saveWgAdminProfile(p: WgAdminProfile) {
        val o = JSONObject()
            .put("privateKey", p.privateKey)
            .put("publicKey", p.publicKey)
            .put("assignedIpCidr", p.assignedIpCidr)
            .put("hubPublicKey", p.hubPublicKey)
            .put("hubEndpoint", p.hubEndpoint)
        prefs.edit().putString("wg_admin_profile", o.toString()).apply()
    }

    fun getWgPeers(): List<WgPeerRecord> {
        val raw = prefs.getString("wg_peers", "[]") ?: "[]"
        val arr = runCatching { JSONArray(raw) }.getOrElse { JSONArray() }
        val list = mutableListOf<WgPeerRecord>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            list.add(
                WgPeerRecord(
                    label = o.optString("label"),
                    type = o.optString("type"),
                    publicKey = o.optString("publicKey"),
                    ipCidr = o.optString("ipCidr")
                )
            )
        }
        return list
    }

    fun saveWgPeers(list: List<WgPeerRecord>) {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(
                JSONObject()
                    .put("label", p.label)
                    .put("type", p.type)
                    .put("publicKey", p.publicKey)
                    .put("ipCidr", p.ipCidr)
            )
        }
        prefs.edit().putString("wg_peers", arr.toString()).apply()
    }

    fun saveLastBackupJson(json: String) {
        prefs.edit().putString("last_backup_json", json).apply()
    }

    fun getLastBackupJson(): String? = prefs.getString("last_backup_json", null)

    fun isDemoMode(): Boolean = prefs.getBoolean("demo_mode_enabled", false)

    fun setDemoMode(enabled: Boolean) {
        prefs.edit().putBoolean("demo_mode_enabled", enabled).apply()
    }

    fun getMonthlyBaseBill(routerId: String): Int =
        prefs.getInt("monthly_bill_$routerId", 500).coerceAtLeast(1)

    fun setMonthlyBaseBill(routerId: String, amount: Int) {
        prefs.edit().putInt("monthly_bill_$routerId", amount.coerceAtLeast(1)).apply()
    }
}
