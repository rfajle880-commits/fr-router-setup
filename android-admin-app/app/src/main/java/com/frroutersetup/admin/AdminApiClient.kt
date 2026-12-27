package com.frroutersetup.admin

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

data class RouterHealth(
    val online: Boolean,
    val routerName: String = "",
    val cpuLoad: String = "0.00",
    val ramFreeKb: Int = 0,
    val ramTotalKb: Int = 0,
    val flashUsedPct: Int = 0,
    val flashWarning: Boolean = false,
    val activeUsers: Int = 0,
    val pendingRequests: Int = 0,
    val wgRole: String = "none",
    val wgIp: String = ""
)

data class PayRequestItem(
    val id: Int,
    val phone: String,
    val macAddress: String,
    val packageName: String,
    val priceBdt: Int,
    val method: String,
    val trxId: String,
    val status: String,
    val createdAt: String
)

data class UserItem(
    val id: Int,
    val phone: String,
    val macAddress: String,
    val sessionToken: String,
    val packageName: String,
    val speedDownKbps: Int,
    val speedUpKbps: Int,
    val dataLimitMb: Int,
    val dataUsedMb: Int,
    val status: String,
    val remainingSeconds: Long
)

data class AdminItem(
    val id: Int,
    val username: String,
    val role: String,
    val apiToken: String
)

data class PkgItem(
    val id: Int,
    val name: String,
    val durationMinutes: Int,
    val speedDownKbps: Int,
    val speedUpKbps: Int,
    val dataLimitMb: Int,
    val priceBdt: Int
)

data class WgLivePeer(
    val publicKey: String,
    val endpoint: String,
    val allowedIps: String,
    val latestHandshake: Long,
    val online: Boolean,
    val rxBytes: Long,
    val txBytes: Long
)

object AdminApiClient {

    private suspend fun call(
        router: RouterEntry,
        method: String,
        path: String,
        body: JSONObject? = null
    ): Pair<Int, JSONObject> = withContext(Dispatchers.IO) {
        val url = router.baseUrl.trimEnd('/') + path
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 5000
            readTimeout = 8000
            setRequestProperty("Accept", "application/json")
            if (router.apiToken.isNotBlank()) {
                setRequestProperty("Authorization", "Bearer ${router.apiToken}")
            }
            if (body != null) {
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }
        }
        if (body != null) {
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body.toString()) }
        }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val text = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).readText() } ?: "{}"
        conn.disconnect()
        val json = runCatching { JSONObject(text) }.getOrElse { JSONObject() }
        Pair(code, json)
    }

    suspend fun login(baseUrl: String, username: String, password: String): Result<String> = runCatching {
        val dummy = RouterEntry(id = "", name = "", baseUrl = baseUrl, apiToken = "")
        val (code, json) = call(
            dummy,
            "POST",
            "/admin/login",
            JSONObject().put("username", username).put("password", password)
        )
        if (code !in 200..299 || !json.optBoolean("ok", false)) {
            error(json.optString("error", "লগইন ব্যর্থ ($code)"))
        }
        json.getString("token")
    }

    suspend fun getHealth(router: RouterEntry): RouterHealth {
        return runCatching {
            val (code, j) = call(router, "GET", "/admin/health")
            if (code !in 200..299 || !j.optBoolean("ok", false)) return RouterHealth(online = false)
            RouterHealth(
                online = true,
                routerName = j.optString("router_name", router.name),
                cpuLoad = j.optString("cpu_load", "0.00"),
                ramFreeKb = j.optInt("ram_free_kb"),
                ramTotalKb = j.optInt("ram_total_kb"),
                flashUsedPct = j.optInt("flash_used_pct"),
                flashWarning = j.optBoolean("flash_warning", false),
                activeUsers = j.optInt("active_users"),
                pendingRequests = j.optInt("pending_requests"),
                wgRole = j.optString("wg_role", "none"),
                wgIp = j.optString("wg_ip", "")
            )
        }.getOrElse { RouterHealth(online = false) }
    }

    suspend fun getRequests(router: RouterEntry, status: String = "pending"): Result<List<PayRequestItem>> = runCatching {
        val (code, j) = call(router, "GET", "/admin/requests?status=$status")
        if (code !in 200..299) error(j.optString("error", "Error $code"))
        val arr = j.optJSONArray("requests") ?: JSONArray()
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            PayRequestItem(
                id = o.optInt("id"),
                phone = o.optString("phone"),
                macAddress = o.optString("mac_address"),
                packageName = o.optString("package_name"),
                priceBdt = o.optInt("price_bdt"),
                method = o.optString("method"),
                trxId = o.optString("trx_id"),
                status = o.optString("status"),
                createdAt = o.optString("created_at")
            )
        }
    }

    suspend fun approveRequest(router: RouterEntry, id: Int): Result<String> = runCatching {
        val (code, j) = call(router, "POST", "/admin/requests/$id/approve", JSONObject())
        if (code !in 200..299) error(j.optString("error", "Approve failed"))
        j.optString("message", "Approved!")
    }

    suspend fun rejectRequest(router: RouterEntry, id: Int): Result<String> = runCatching {
        val (code, j) = call(router, "POST", "/admin/requests/$id/reject", JSONObject())
        if (code !in 200..299) error(j.optString("error", "Reject failed"))
        j.optString("message", "Rejected")
    }

    suspend fun getUsers(router: RouterEntry): Result<List<UserItem>> = runCatching {
        val (code, j) = call(router, "GET", "/admin/users")
        if (code !in 200..299) error(j.optString("error", "Error $code"))
        val arr = j.optJSONArray("users") ?: JSONArray()
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            UserItem(
                id = o.optInt("id"),
                phone = o.optString("phone"),
                macAddress = o.optString("mac_address"),
                sessionToken = o.optString("session_token"),
                packageName = o.optString("package_name"),
                speedDownKbps = o.optInt("speed_down_kbps"),
                speedUpKbps = o.optInt("speed_up_kbps"),
                dataLimitMb = o.optInt("data_limit_mb"),
                dataUsedMb = o.optInt("data_used_mb"),
                status = o.optString("status"),
                remainingSeconds = o.optLong("remaining_seconds")
            )
        }
    }

    suspend fun controlUser(
        router: RouterEntry,
        userId: Int,
        action: String,
        downKbps: Int? = null,
        upKbps: Int? = null,
        addMinutes: Int = 0
    ): Result<Unit> = runCatching {
        val body = JSONObject().put("action", action)
        if (downKbps != null) body.put("speed_down_kbps", downKbps)
        if (upKbps != null) body.put("speed_up_kbps", upKbps)
        if (addMinutes != 0) body.put("add_minutes", addMinutes)
        val (code, j) = call(router, "POST", "/admin/users/$userId/control", body)
        if (code !in 200..299) error(j.optString("error", "Control error"))
    }

    suspend fun getPackages(router: RouterEntry): Result<List<PkgItem>> = runCatching {
        val (code, j) = call(router, "GET", "/admin/packages")
        if (code !in 200..299) error(j.optString("error", "Error"))
        val arr = j.optJSONArray("packages") ?: JSONArray()
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            PkgItem(
                id = o.optInt("id"),
                name = o.optString("name"),
                durationMinutes = o.optInt("duration_minutes"),
                speedDownKbps = o.optInt("speed_down_kbps"),
                speedUpKbps = o.optInt("speed_up_kbps"),
                dataLimitMb = o.optInt("data_limit_mb"),
                priceBdt = o.optInt("price_bdt")
            )
        }
    }

    suspend fun addPackage(
        router: RouterEntry,
        name: String,
        durationMin: Int,
        downKbps: Int,
        upKbps: Int,
        dataLimitMb: Int,
        priceBdt: Int
    ): Result<Unit> = runCatching {
        val body = JSONObject()
            .put("name", name)
            .put("duration_minutes", durationMin)
            .put("speed_down_kbps", downKbps)
            .put("speed_up_kbps", upKbps)
            .put("data_limit_mb", dataLimitMb)
            .put("price_bdt", priceBdt)
        val (code, j) = call(router, "POST", "/admin/packages", body)
        if (code !in 200..299) error(j.optString("error", "Add package failed"))
    }

    suspend fun generateVouchers(router: RouterEntry, packageId: Int, count: Int): Result<List<String>> = runCatching {
        val (code, j) = call(
            router,
            "POST",
            "/admin/vouchers/generate",
            JSONObject().put("package_id", packageId).put("count", count)
        )
        if (code !in 200..299) error(j.optString("error", "Voucher generation failed"))
        val arr = j.optJSONArray("codes") ?: JSONArray()
        List(arr.length()) { i -> arr.getString(i) }
    }

    suspend fun getAdmins(router: RouterEntry): Result<List<AdminItem>> = runCatching {
        val (code, j) = call(router, "GET", "/admin/admins")
        if (code !in 200..299) error(j.optString("error", "Error"))
        val arr = j.optJSONArray("admins") ?: JSONArray()
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            AdminItem(
                id = o.optInt("id"),
                username = o.optString("username"),
                role = o.optString("role"),
                apiToken = o.optString("api_token")
            )
        }
    }

    suspend fun createAdmin(router: RouterEntry, username: String, password: String, role: String): Result<AdminItem> =
        runCatching {
            val (code, j) = call(
                router,
                "POST",
                "/admin/admins",
                JSONObject().put("username", username).put("password", password).put("role", role)
            )
            if (code !in 200..299) error(j.optString("error", "Create admin failed"))
            AdminItem(0, j.optString("username"), j.optString("role"), j.optString("api_token"))
        }

    suspend fun updateBilling(router: RouterEntry, routerName: String, bkash: String, nagad: String): Result<String> =
        runCatching {
            val (code, j) = call(
                router,
                "POST",
                "/admin/settings/billing",
                JSONObject().put("router_name", routerName).put("bkash_no", bkash).put("nagad_no", nagad)
            )
            if (code !in 200..299) error(j.optString("error", "Update failed"))
            j.optString("message", "Saved")
        }

    suspend fun applyNetwork(
        router: RouterEntry,
        wanMode: String,
        pppoeUser: String,
        pppoePass: String,
        wifiSsid: String,
        hostname: String
    ): Result<String> = runCatching {
        val (code, j) = call(
            router,
            "POST",
            "/admin/settings/network",
            JSONObject()
                .put("wan_mode", wanMode)
                .put("pppoe_user", pppoeUser)
                .put("pppoe_pass", pppoePass)
                .put("wifi_ssid", wifiSsid)
                .put("hostname", hostname)
        )
        if (code !in 200..299) error(j.optString("error", "Network apply failed"))
        j.optString("message", "Network applied")
    }

    suspend fun exportConfig(router: RouterEntry): Result<String> = runCatching {
        val (code, j) = call(router, "GET", "/admin/config/export")
        if (code !in 200..299) error(j.optString("error", "Export failed"))
        j.toString(2)
    }

    suspend fun importConfig(router: RouterEntry, jsonText: String): Result<String> = runCatching {
        val (code, j) = call(router, "POST", "/admin/config/import", JSONObject(jsonText))
        if (code !in 200..299) error(j.optString("error", "Import failed"))
        j.optString("message", "Cloned successfully")
    }

    suspend fun setupWgHub(
        router: RouterEntry,
        privateKey: String,
        publicKey: String,
        publicEndpoint: String,
        port: Int = 51820
    ): Result<Unit> = runCatching {
        val body = JSONObject()
            .put("private_key", privateKey)
            .put("public_key", publicKey)
            .put("ip_cidr", "10.8.0.1/24")
            .put("listen_port", port)
            .put("public_endpoint", publicEndpoint)
        val (code, j) = call(router, "POST", "/admin/wireguard/hub", body)
        if (code !in 200..299) error(j.optString("error", "Hub setup failed"))
    }

    suspend fun setupWgSpoke(
        router: RouterEntry,
        privateKey: String,
        ipCidr: String,
        hubPubKey: String,
        hubHost: String,
        hubPort: Int = 51820
    ): Result<Unit> = runCatching {
        val body = JSONObject()
            .put("private_key", privateKey)
            .put("ip_cidr", ipCidr)
            .put("hub_public_key", hubPubKey)
            .put("hub_host", hubHost)
            .put("hub_port", hubPort)
        val (code, j) = call(router, "POST", "/admin/wireguard/spoke", body)
        if (code !in 200..299) error(j.optString("error", "Spoke setup failed"))
    }

    suspend fun addWgPeer(router: RouterEntry, pubKey: String, allowedIp: String, label: String): Result<Unit> =
        runCatching {
            val (code, j) = call(
                router,
                "POST",
                "/admin/wireguard/peer",
                JSONObject().put("public_key", pubKey).put("allowed_ip", allowedIp).put("label", label)
            )
            if (code !in 200..299) error(j.optString("error", "Add peer failed"))
        }

    suspend fun revokeWgPeer(router: RouterEntry, pubKey: String): Result<Unit> = runCatching {
        val (code, j) = call(
            router,
            "POST",
            "/admin/wireguard/peer/revoke",
            JSONObject().put("public_key", pubKey)
        )
        if (code !in 200..299) error(j.optString("error", "Revoke failed"))
    }

    suspend fun getWgStatus(router: RouterEntry): Result<List<WgLivePeer>> = runCatching {
        val (code, j) = call(router, "GET", "/admin/wireguard/status")
        if (code !in 200..299) error(j.optString("error", "Status failed"))
        val arr = j.optJSONArray("peers") ?: JSONArray()
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            WgLivePeer(
                publicKey = o.optString("public_key"),
                endpoint = o.optString("endpoint"),
                allowedIps = o.optString("allowed_ips"),
                latestHandshake = o.optLong("latest_handshake"),
                online = o.optBoolean("online", false),
                rxBytes = o.optLong("rx_bytes"),
                txBytes = o.optLong("tx_bytes")
            )
        }
    }
}
