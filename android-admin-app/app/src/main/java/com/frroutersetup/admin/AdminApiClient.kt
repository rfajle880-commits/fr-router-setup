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

    // TODO: Set to false when removing Demo mode in production release
    const val ENABLE_DEMO_MODE = true

    private val demoRequests = mutableListOf(
        JSONObject()
            .put("id", 101)
            .put("phone", "01711223344")
            .put("mac_address", "aa:bb:cc:dd:ee:11")
            .put("package_name", "৭ দিন সুপার (10 Mbps)")
            .put("price_bdt", 100)
            .put("method", "bkash")
            .put("trx_id", "BKA9X2M4P1")
            .put("status", "pending")
            .put("created_at", "2026-12-28 10:30:00")
    )
    private val demoUsers = mutableListOf(
        JSONObject()
            .put("id", 1)
            .put("phone", "01819001122")
            .put("mac_address", "11:22:33:44:55:01")
            .put("session_token", "FR-DEMO88")
            .put("package_name", "১ মাস প্রো (20 Mbps)")
            .put("speed_down_kbps", 20480)
            .put("speed_up_kbps", 8192)
            .put("data_limit_mb", 0)
            .put("data_used_mb", 640)
            .put("status", "active")
            .put("remaining_seconds", 864000L)
    )
    private val demoPackages = mutableListOf(
        JSONObject().put("id", 1).put("name", "১ দিন প্যাক (5 Mbps)").put("duration_minutes", 1440).put("speed_down_kbps", 5120).put("speed_up_kbps", 2048).put("data_limit_mb", 0).put("price_bdt", 17),
        JSONObject().put("id", 2).put("name", "৩ দিন প্যাক (8 Mbps)").put("duration_minutes", 4320).put("speed_down_kbps", 8192).put("speed_up_kbps", 3072).put("data_limit_mb", 0).put("price_bdt", 50),
        JSONObject().put("id", 3).put("name", "৭ দিন সুপার (10 Mbps)").put("duration_minutes", 10080).put("speed_down_kbps", 10240).put("speed_up_kbps", 4096).put("data_limit_mb", 15360).put("price_bdt", 117),
        JSONObject().put("id", 4).put("name", "১৫ দিন ফ্যামিলি (15 Mbps)").put("duration_minutes", 21600).put("speed_down_kbps", 15360).put("speed_up_kbps", 5120).put("data_limit_mb", 40960).put("price_bdt", 250),
        JSONObject().put("id", 5).put("name", "৩০ দিন মাসিক (20 Mbps)").put("duration_minutes", 43200).put("speed_down_kbps", 20480).put("speed_up_kbps", 8192).put("data_limit_mb", 0).put("price_bdt", 500)
    )
    private val demoAdmins = mutableListOf(
        JSONObject().put("id", 1).put("username", "admin").put("role", "super_admin").put("api_token", "adm_demo_token_001")
    )
    private val demoWgPeers = mutableListOf<JSONObject>()

    private fun handleDemoCall(method: String, pathWithQuery: String, body: JSONObject?): Pair<Int, JSONObject> {
        val path = pathWithQuery.substringBefore("?")
        return when {
            method == "GET" && path == "/admin/health" -> 200 to JSONObject()
                .put("ok", true)
                .put("router_name", "Demo FR Router (প্র্যাকটিস)")
                .put("cpu_load", "0.18")
                .put("ram_free_kb", 82000)
                .put("ram_total_kb", 131072)
                .put("flash_used_pct", 34)
                .put("flash_warning", false)
                .put("active_users", demoUsers.count { it.optString("status") == "active" })
                .put("pending_requests", demoRequests.count { it.optString("status") == "pending" })
                .put("wg_role", "hub")
                .put("wg_ip", "10.8.0.1/24")

            method == "GET" && path == "/admin/requests" -> 200 to JSONObject()
                .put("ok", true)
                .put("requests", JSONArray(demoRequests.filter { it.optString("status") == "pending" }))

            method == "POST" && path.matches(Regex("^/admin/requests/\\d+/approve$")) -> {
                val id = path.split("/")[3].toIntOrNull()
                val req = demoRequests.firstOrNull { it.optInt("id") == id }
                req?.put("status", "approved")
                if (req != null) {
                    demoUsers.add(
                        0,
                        JSONObject()
                            .put("id", demoUsers.size + 10)
                            .put("phone", req.optString("phone"))
                            .put("mac_address", req.optString("mac_address"))
                            .put("session_token", "FR-OK" + (100..999).random())
                            .put("package_name", req.optString("package_name"))
                            .put("speed_down_kbps", 10240)
                            .put("speed_up_kbps", 4096)
                            .put("data_limit_mb", 15360)
                            .put("data_used_mb", 0)
                            .put("status", "active")
                            .put("remaining_seconds", 604800L)
                    )
                }
                200 to JSONObject().put("ok", true).put("message", "Demo: পেমেন্ট Approve হয়েছে এবং ইন্টারনেট চালু!")
            }

            method == "POST" && path.matches(Regex("^/admin/requests/\\d+/reject$")) -> {
                val id = path.split("/")[3].toIntOrNull()
                demoRequests.firstOrNull { it.optInt("id") == id }?.put("status", "rejected")
                200 to JSONObject().put("ok", true).put("message", "Demo: রিকোয়েস্ট বাতিল হয়েছে")
            }

            method == "GET" && path == "/admin/users" -> 200 to JSONObject()
                .put("ok", true).put("users", JSONArray(demoUsers))

            method == "POST" && path.matches(Regex("^/admin/users/\\d+/control$")) -> {
                val id = path.split("/")[3].toIntOrNull()
                val u = demoUsers.firstOrNull { it.optInt("id") == id }
                if (u != null && body != null) {
                    when (body.optString("action")) {
                        "block" -> u.put("status", "blocked")
                        "unblock" -> u.put("status", "active")
                        else -> {
                            if (body.has("speed_down_kbps")) u.put("speed_down_kbps", body.optInt("speed_down_kbps"))
                            u.put("remaining_seconds", u.optLong("remaining_seconds") + body.optInt("add_minutes", 0) * 60L)
                        }
                    }
                }
                200 to JSONObject().put("ok", true)
            }

            method == "GET" && path == "/admin/packages" -> 200 to JSONObject()
                .put("ok", true).put("packages", JSONArray(demoPackages))

            method == "POST" && path == "/admin/packages" -> {
                if (body != null) {
                    demoPackages.add(JSONObject(body.toString()).put("id", demoPackages.size + 1))
                }
                201 to JSONObject().put("ok", true)
            }

            method == "PUT" && path.matches(Regex("^/admin/packages/\\d+$")) -> {
                val id = path.split("/").lastOrNull()?.toIntOrNull()
                val idx = demoPackages.indexOfFirst { it.optInt("id") == id }
                if (idx >= 0 && body != null) {
                    demoPackages[idx] = JSONObject(body.toString()).put("id", id)
                }
                200 to JSONObject().put("ok", true)
            }

            method == "DELETE" && path.matches(Regex("^/admin/packages/\\d+$")) -> {
                val id = path.split("/").lastOrNull()?.toIntOrNull()
                demoPackages.removeAll { it.optInt("id") == id }
                200 to JSONObject().put("ok", true).put("message", "Demo: প্যাকেজ মুছে ফেলা হয়েছে")
            }

            method == "POST" && path == "/admin/vouchers/generate" -> {
                val cnt = (body?.optInt("count", 10) ?: 10).coerceIn(1, 50)
                val codes = JSONArray()
                repeat(cnt) { codes.put("FR-" + (100000..999999).random()) }
                201 to JSONObject().put("ok", true).put("codes", codes)
            }

            method == "GET" && path == "/admin/admins" -> 200 to JSONObject()
                .put("ok", true).put("admins", JSONArray(demoAdmins))

            method == "POST" && path == "/admin/admins" -> {
                val uname = body?.optString("username", "mgr") ?: "mgr"
                val role = body?.optString("role", "manager") ?: "manager"
                val tok = "adm_demo_" + (1000..9999).random()
                demoAdmins.add(JSONObject().put("id", demoAdmins.size + 1).put("username", uname).put("role", role).put("api_token", tok))
                201 to JSONObject().put("ok", true).put("username", uname).put("role", role).put("api_token", tok)
            }

            method == "GET" && path == "/admin/config/export" -> 200 to JSONObject()
                .put("ok", true).put("brand", "FR Router Setup").put("packages", JSONArray(demoPackages))

            method == "POST" && path == "/admin/config/import" -> 200 to JSONObject()
                .put("ok", true).put("message", "Demo: সেটিংস সফলভাবে ক্লোন হয়েছে!")

            method == "POST" && path == "/admin/settings/billing" -> 200 to JSONObject()
                .put("ok", true).put("message", "Demo: বিলিং সেটিংস সেভ হয়েছে")

            method == "POST" && path == "/admin/settings/network" -> 200 to JSONObject()
                .put("ok", true).put("message", "Demo: নেটওয়ার্ক ও WiFi সেটিংস প্রয়োগ হয়েছে!")

            method == "POST" && path == "/admin/wireguard/hub" -> 200 to JSONObject().put("ok", true)
            method == "POST" && path == "/admin/wireguard/spoke" -> 200 to JSONObject().put("ok", true)
            method == "POST" && path == "/admin/wireguard/peer" -> {
                if (body != null) {
                    demoWgPeers.add(
                        JSONObject()
                            .put("public_key", body.optString("public_key"))
                            .put("endpoint", "103.10.20.30:51820")
                            .put("allowed_ips", body.optString("allowed_ip"))
                            .put("latest_handshake", System.currentTimeMillis() / 1000)
                            .put("online", true)
                            .put("rx_bytes", 245760L)
                            .put("tx_bytes", 512000L)
                    )
                }
                200 to JSONObject().put("ok", true)
            }
            method == "POST" && path == "/admin/wireguard/peer/revoke" -> {
                val pk = body?.optString("public_key")
                demoWgPeers.removeAll { it.optString("public_key") == pk }
                200 to JSONObject().put("ok", true)
            }
            method == "GET" && path == "/admin/wireguard/status" -> 200 to JSONObject()
                .put("ok", true).put("peers", JSONArray(demoWgPeers))

            else -> 200 to JSONObject().put("ok", true)
        }
    }

    private suspend fun call(
        router: RouterEntry,
        method: String,
        path: String,
        body: JSONObject? = null
    ): Pair<Int, JSONObject> = withContext(Dispatchers.IO) {
        if (router.baseUrl.startsWith("demo://")) {
            return@withContext handleDemoCall(method, path, body)
        }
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

    suspend fun updatePackage(
        router: RouterEntry,
        packageId: Int,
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
            .put("is_active", 1)
        val (code, j) = call(router, "PUT", "/admin/packages/$packageId", body)
        if (code !in 200..299) error(j.optString("error", "Update package failed"))
    }

    suspend fun deletePackage(router: RouterEntry, packageId: Int): Result<Unit> = runCatching {
        val (code, j) = call(router, "DELETE", "/admin/packages/$packageId")
        if (code !in 200..299) error(j.optString("error", "Delete package failed"))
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
