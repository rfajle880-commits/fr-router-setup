package com.frroutersetup.user

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.URL

data class PackageItem(
    val id: Int,
    val name: String,
    val durationMinutes: Int,
    val speedDownKbps: Int,
    val speedUpKbps: Int,
    val dataLimitMb: Int,
    val priceBdt: Int
)

data class PortalInfo(
    val brandName: String,
    val routerName: String,
    val bkashNo: String,
    val nagadNo: String,
    val notice: String,
    val clientMac: String,
    val clientIp: String,
    val packages: List<PackageItem>,
    val isDemo: Boolean = false
)

data class UserStatus(
    val state: String,
    val packageName: String,
    val sessionToken: String,
    val remainingSeconds: Long,
    val dataLimitMb: Int,
    val dataUsedMb: Int,
    val remainingMb: Int,
    val trxId: String
)

object ApiClient {

    // TODO: Set to false in future release when Demo mode should be removed
    const val ENABLE_DEMO_MODE = true

    private val demoUsedTrx = mutableSetOf<String>()
    private var demoStatus = UserStatus(
        state = "none",
        packageName = "",
        sessionToken = "",
        remainingSeconds = 0L,
        dataLimitMb = 0,
        dataUsedMb = 0,
        remainingMb = -1,
        trxId = ""
    )
    private var demoPendingSinceMs = 0L
    private var demoPendingPkg: PackageItem? = null

    private fun demoPackages(): List<PackageItem> = listOf(
        PackageItem(1, "১ দিন প্যাক (5 Mbps)", 1440, 5120, 2048, 0, 17),
        PackageItem(2, "৩ দিন প্যাক (8 Mbps)", 4320, 8192, 3072, 0, 50),
        PackageItem(3, "৭ দিন সুপার (10 Mbps)", 10080, 10240, 4096, 15360, 117),
        PackageItem(4, "১৫ দিন ফ্যামিলি (15 Mbps)", 21600, 15360, 5120, 40960, 250),
        PackageItem(5, "৩০ দিন মাসিক (20 Mbps)", 43200, 20480, 8192, 0, 500)
    )

    fun demoPortalInfo(): PortalInfo = PortalInfo(
        brandName = "FR Router Setup",
        routerName = "Demo প্র্যাকটিস হটস্পট",
        bkashNo = "01700000000",
        nagadNo = "01800000000",
        notice = "Demo মোড: যেকোনো প্যাকেজ বেছে bKash/Nagad-এ পেমেন্ট সাবমিট করে ফ্লো টেস্ট করুন।",
        clientMac = "aa:bb:cc:dd:ee:demo",
        clientIp = "192.168.1.50",
        packages = demoPackages(),
        isDemo = true
    )

    fun demoGetStatus(): UserStatus {
        if (demoStatus.state == "pending" && demoPendingSinceMs > 0L && System.currentTimeMillis() - demoPendingSinceMs >= 5000L) {
            val pkg = demoPendingPkg ?: demoPackages().first()
            demoStatus = UserStatus(
                state = "active",
                packageName = pkg.name,
                sessionToken = "FR-DEMO88",
                remainingSeconds = pkg.durationMinutes * 60L,
                dataLimitMb = pkg.dataLimitMb,
                dataUsedMb = 12,
                remainingMb = if (pkg.dataLimitMb > 0) pkg.dataLimitMb - 12 else -1,
                trxId = demoStatus.trxId
            )
            demoPendingSinceMs = 0L
        }
        return demoStatus
    }

    fun demoSubmitPayment(phone: String, packageId: Int, trxId: String): Result<String> {
        val cleanPhone = phone.filter { it.isDigit() || it == '+' }
        if (cleanPhone.length < 6) return Result.failure(IllegalArgumentException("সঠিক মোবাইল নম্বর দিন"))
        val cleanTrx = trxId.trim().uppercase()
        if (cleanTrx.length < 5) return Result.failure(IllegalArgumentException("সঠিক Transaction ID (TrxID) লিখুন"))
        if (!demoUsedTrx.add(cleanTrx)) {
            return Result.failure(IllegalStateException("সতর্কতা: এই Transaction ID ($cleanTrx) ইতোমধ্যে ব্যবহৃত হয়েছে!"))
        }
        val pkg = demoPackages().firstOrNull { it.id == packageId } ?: demoPackages().first()
        demoPendingPkg = pkg
        demoPendingSinceMs = System.currentTimeMillis()
        demoStatus = UserStatus(
            state = "pending",
            packageName = pkg.name,
            sessionToken = "",
            remainingSeconds = 0L,
            dataLimitMb = pkg.dataLimitMb,
            dataUsedMb = 0,
            remainingMb = -1,
            trxId = cleanTrx
        )
        return Result.success("Demo: আপনার পেমেন্ট সাবমিট হয়েছে — ৫ সেকেন্ডে অটো Approve হবে!")
    }

    fun demoActivateVoucher(code: String): Result<Pair<String, String>> {
        val clean = code.trim().uppercase()
        if (clean.length < 4) return Result.failure(IllegalArgumentException("সঠিক ভাউচার কোড লিখুন (যেমন: FR-DEMO10)"))
        val pkg = demoPackages()[2]
        demoStatus = UserStatus(
            state = "active",
            packageName = pkg.name,
            sessionToken = "FR-DEMO88",
            remainingSeconds = pkg.durationMinutes * 60L,
            dataLimitMb = pkg.dataLimitMb,
            dataUsedMb = 0,
            remainingMb = pkg.dataLimitMb,
            trxId = clean
        )
        return Result.success("FR-DEMO88" to "Demo: ভাউচার ($clean) সক্রিয় হয়েছে!")
    }

    fun demoReconnect(pin: String): Result<Pair<String, String>> {
        val clean = pin.trim().uppercase()
        if (clean.isBlank()) return Result.failure(IllegalArgumentException("Session PIN দিন (Demo: FR-DEMO88)"))
        val pkg = demoPackages().first()
        demoStatus = UserStatus(
            state = "active",
            packageName = pkg.name,
            sessionToken = clean,
            remainingSeconds = pkg.durationMinutes * 60L,
            dataLimitMb = pkg.dataLimitMb,
            dataUsedMb = 5,
            remainingMb = -1,
            trxId = ""
        )
        return Result.success(clean to "Demo: ডিভাইস পুনরায় সংযুক্ত হয়েছে!")
    }

    fun detectGatewayBaseUrl(context: Context): String {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm != null) {
            val net = cm.activeNetwork
            val caps = cm.getNetworkCapabilities(net)
            if (caps != null && caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                val lp = cm.getLinkProperties(net)
                val gw = lp?.routes
                    ?.firstOrNull { it.isDefaultRoute && it.gateway is Inet4Address }
                    ?.gateway?.hostAddress
                if (!gw.isNullOrBlank()) {
                    return "http://$gw:8080/api/v1"
                }
            }
        }
        return "http://192.168.1.1:8080/api/v1"
    }

    private suspend fun request(baseUrl: String, method: String, path: String, body: JSONObject? = null): Pair<Int, JSONObject> =
        withContext(Dispatchers.IO) {
            val conn = (URL(baseUrl.trimEnd('/') + path).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = 6000
                readTimeout = 8000
                setRequestProperty("Accept", "application/json")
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

    suspend fun getPortalInfo(baseUrl: String): Result<PortalInfo> = runCatching {
        val (code, json) = request(baseUrl, "GET", "/portal/info")
        if (code !in 200..299 || !json.optBoolean("ok", false)) {
            error(json.optString("error", "রাউটারের সাথে সংযোগ ব্যর্থ ($code)"))
        }
        val arr = json.optJSONArray("packages")
        val list = mutableListOf<PackageItem>()
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val p = arr.getJSONObject(i)
                list.add(
                    PackageItem(
                        id = p.optInt("id"),
                        name = p.optString("name"),
                        durationMinutes = p.optInt("duration_minutes"),
                        speedDownKbps = p.optInt("speed_down_kbps"),
                        speedUpKbps = p.optInt("speed_up_kbps"),
                        dataLimitMb = p.optInt("data_limit_mb"),
                        priceBdt = p.optInt("price_bdt")
                    )
                )
            }
        }
        PortalInfo(
            brandName = json.optString("brand_name", "FR Router Setup"),
            routerName = json.optString("router_name", "FR Hotspot"),
            bkashNo = json.optString("bkash_no", ""),
            nagadNo = json.optString("nagad_no", ""),
            notice = json.optString("portal_notice", ""),
            clientMac = json.optString("client_mac", ""),
            clientIp = json.optString("client_ip", ""),
            packages = list
        )
    }

    suspend fun getStatus(baseUrl: String, mac: String, token: String): Result<UserStatus> = runCatching {
        val q = buildString {
            append("/portal/status?")
            if (mac.isNotBlank()) append("mac=").append(mac).append("&")
            if (token.isNotBlank()) append("token=").append(token)
        }
        val (code, json) = request(baseUrl, "GET", q)
        if (code !in 200..299) error(json.optString("error", "Status error $code"))
        val u = json.optJSONObject("user")
        val req = json.optJSONObject("request")
        UserStatus(
            state = json.optString("state", "none"),
            packageName = u?.optString("package_name", "") ?: "",
            sessionToken = u?.optString("session_token", token) ?: token,
            remainingSeconds = json.optLong("remaining_seconds", 0L),
            dataLimitMb = u?.optInt("data_limit_mb", 0) ?: 0,
            dataUsedMb = u?.optInt("data_used_mb", 0) ?: 0,
            remainingMb = json.optInt("remaining_mb", -1),
            trxId = req?.optString("trx_id", "") ?: ""
        )
    }

    suspend fun submitPayment(
        baseUrl: String,
        phone: String,
        mac: String,
        packageId: Int,
        method: String,
        trxId: String
    ): Result<String> = runCatching {
        val body = JSONObject()
            .put("phone", phone)
            .put("mac_address", mac)
            .put("package_id", packageId)
            .put("method", method)
            .put("trx_id", trxId)
        val (code, json) = request(baseUrl, "POST", "/portal/payment-request", body)
        if (code !in 200..299) error(json.optString("error", "সাবমিট ব্যর্থ ($code)"))
        json.optString("message", "পেমেন্ট সাবমিট হয়েছে")
    }

    suspend fun activateVoucher(baseUrl: String, voucherCode: String, phone: String, mac: String): Result<Pair<String, String>> =
        runCatching {
            val body = JSONObject()
                .put("code", voucherCode)
                .put("phone", phone)
                .put("mac_address", mac)
            val (code, json) = request(baseUrl, "POST", "/portal/voucher-activate", body)
            if (code !in 200..299) error(json.optString("error", "ভাউচার ব্যর্থ ($code)"))
            Pair(json.optString("session_token", ""), json.optString("message", "ভাউচার চালু হয়েছে"))
        }

    suspend fun reconnect(baseUrl: String, phone: String, pin: String, mac: String): Result<Pair<String, String>> =
        runCatching {
            val body = JSONObject()
                .put("phone", phone)
                .put("token", pin)
                .put("mac_address", mac)
            val (code, json) = request(baseUrl, "POST", "/portal/reconnect", body)
            if (code !in 200..299) error(json.optString("error", "রিকানেক্ট ব্যর্থ ($code)"))
            Pair(json.optString("session_token", pin), json.optString("message", "পুনরায় সংযুক্ত হয়েছে"))
        }
}
