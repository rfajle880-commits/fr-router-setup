package com.frroutersetup.user

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Color(0xFF0F766E),
                    secondary = Color(0xFF0284C7),
                    background = Color(0xFFF1F5F9)
                )
            ) {
                UserAppScreen()
            }
        }
    }
}

@Composable
fun UserAppScreen() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("fr_user_prefs", Context.MODE_PRIVATE) }
    val scope = rememberCoroutineScope()

    var baseUrl by remember {
        mutableStateOf(prefs.getString("router_url", null) ?: ApiClient.detectGatewayBaseUrl(context))
    }
    var savedToken by remember { mutableStateOf(prefs.getString("session_token", "") ?: "") }
    var portalInfo by remember { mutableStateOf<PortalInfo?>(null) }
    var userStatus by remember { mutableStateOf<UserStatus?>(null) }
    var countdownSec by remember { mutableLongStateOf(0L) }
    var selectedTab by remember { mutableIntStateOf(0) }
    var selectedPkgId by remember { mutableIntStateOf(0) }
    var payMethod by remember { mutableStateOf("bkash") }
    var phone by remember { mutableStateOf(prefs.getString("phone", "") ?: "") }
    var trxId by remember { mutableStateOf("") }
    var voucherCode by remember { mutableStateOf("") }
    var reconnectPin by remember { mutableStateOf(savedToken) }
    var feedbackMsg by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var loading by remember { mutableStateOf(false) }
    var showUrlDialog by remember { mutableStateOf(false) }

    var demoSwitchEnabled by remember { mutableStateOf(prefs.getBoolean("demo_mode_enabled", false)) }
    var isDemoMode by remember { mutableStateOf(false) }

    fun refreshAll() {
        scope.launch {
            if (demoSwitchEnabled && ApiClient.ENABLE_DEMO_MODE) {
                isDemoMode = true
                val demo = ApiClient.demoPortalInfo()
                portalInfo = demo
                if (selectedPkgId == 0 && demo.packages.isNotEmpty()) {
                    selectedPkgId = demo.packages.first().id
                }
                val st = ApiClient.demoGetStatus()
                userStatus = st
                countdownSec = st.remainingSeconds
                feedbackMsg = null
                loading = false
                return@launch
            }

            loading = true
            isDemoMode = false
            val infoRes = ApiClient.getPortalInfo(baseUrl)
            infoRes.onSuccess { info ->
                isDemoMode = false
                portalInfo = info
                feedbackMsg = null
                if (selectedPkgId == 0 && info.packages.isNotEmpty()) {
                    selectedPkgId = info.packages.first().id
                }
                val stRes = ApiClient.getStatus(baseUrl, info.clientMac, savedToken)
                stRes.onSuccess { st ->
                    userStatus = st
                    countdownSec = st.remainingSeconds
                    if (st.sessionToken.isNotBlank()) {
                        savedToken = st.sessionToken
                        prefs.edit().putString("session_token", st.sessionToken).apply()
                    }
                }
            }.onFailure {
                portalInfo = null
                userStatus = null
                feedbackMsg = Pair(
                    false,
                    "রাউটারের সাথে সংযোগ হচ্ছে না (${it.message ?: "Offline"})। প্র্যাকটিস করতে চাইলে ওপরের 'Demo' সুইচ ON করুন।"
                )
            }
            loading = false
        }
    }

    fun toggleDemoMode(enabled: Boolean) {
        demoSwitchEnabled = enabled
        prefs.edit().putBoolean("demo_mode_enabled", enabled).apply()
        selectedPkgId = 0
        refreshAll()
    }

    LaunchedEffect(baseUrl) { refreshAll() }

    // 1-second live countdown & 5-second polling when pending
    LaunchedEffect(userStatus?.state, countdownSec) {
        if (userStatus?.state == "active" && countdownSec > 0) {
            delay(1000)
            countdownSec -= 1
        }
    }
    LaunchedEffect(userStatus?.state, isDemoMode) {
        if (userStatus?.state == "pending") {
            while (userStatus?.state == "pending") {
                delay(2500)
                if (isDemoMode) {
                    val st = ApiClient.demoGetStatus()
                    userStatus = st
                    countdownSec = st.remainingSeconds
                    if (st.sessionToken.isNotBlank()) {
                        savedToken = st.sessionToken
                    }
                } else {
                    val mac = portalInfo?.clientMac ?: ""
                    ApiClient.getStatus(baseUrl, mac, savedToken).onSuccess { st ->
                        userStatus = st
                        countdownSec = st.remainingSeconds
                    }
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF1F5F9))
    ) {
        // Brand Header
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.linearGradient(listOf(Color(0xFF0F766E), Color(0xFF0369A1))))
                .padding(horizontal = 16.dp, vertical = 18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Wifi, contentDescription = null, tint = Color.White, modifier = Modifier.size(30.dp))
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            portalInfo?.brandName ?: "FR Router Setup",
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 19.sp
                        )
                        Text(
                            "এফ আর রাউটার সেটআপ • ${portalInfo?.routerName ?: "হটস্পট"}",
                            color = Color.White.copy(alpha = 0.9f),
                            fontSize = 12.sp
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (ApiClient.ENABLE_DEMO_MODE) {
                        Text(
                            "Demo",
                            color = if (demoSwitchEnabled) Color(0xFFFDE68A) else Color.White.copy(alpha = 0.8f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.width(4.dp))
                        Switch(
                            checked = demoSwitchEnabled,
                            onCheckedChange = { toggleDemoMode(it) }
                        )
                    }
                    IconButton(onClick = { refreshAll() }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = Color.White)
                    }
                    IconButton(onClick = { showUrlDialog = true }) {
                        Icon(Icons.Default.Settings, contentDescription = "Settings", tint = Color.White)
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (loading) {
                item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth()) }
            }

            if (isDemoMode && ApiClient.ENABLE_DEMO_MODE) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFFFFBEB)),
                        border = BorderStroke(1.dp, Color(0xFFFDE68A)),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("ডেমো / প্র্যাকটিস মোড চালু", fontWeight = FontWeight.Bold, color = Color(0xFF92400E), fontSize = 13.sp)
                                Text("৫টি প্যাকেজ ও পেমেন্ট ফ্লো টেস্ট চলছে। রিয়েল মোডে ফিরতে Demo OFF করুন।", fontSize = 11.sp, color = Color(0xFF78350F))
                            }
                            TextButton(onClick = { toggleDemoMode(false) }) { Text("OFF") }
                        }
                    }
                }
            }

            // Active / Pending Status Card
            item {
                val st = userStatus
                if (st != null && st.state == "active") {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFECFDF5)),
                        border = BorderStroke(1.dp, Color(0xFFA7F3D0)),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            Text("ইন্টারনেট সক্রিয় (Active)", fontWeight = FontWeight.Bold, color = Color(0xFF065F46), fontSize = 16.sp)
                            Spacer(Modifier.height(6.dp))
                            Text("প্যাকেজ: ${st.packageName}", fontWeight = FontWeight.SemiBold)
                            Spacer(Modifier.height(4.dp))
                            Text("বাকি সময়: ${formatSeconds(countdownSec)}", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF0F766E))
                            Spacer(Modifier.height(8.dp))
                            if (st.dataLimitMb > 0) {
                                val progress = (st.dataUsedMb.toFloat() / st.dataLimitMb.toFloat()).coerceIn(0f, 1f)
                                Text("ডাটা ব্যবহার: ${st.dataUsedMb} MB / ${st.dataLimitMb} MB (${st.remainingMb} MB বাকি)", fontSize = 13.sp)
                                Spacer(Modifier.height(4.dp))
                                LinearProgressIndicator(progress = { progress }, modifier = Modifier.fillMaxWidth())
                            } else {
                                Text("ডাটা লিমিট: আনলিমিটেড (খরচ হয়েছে: ${st.dataUsedMb} MB)", fontSize = 13.sp)
                            }
                            if (st.sessionToken.isNotBlank()) {
                                Spacer(Modifier.height(8.dp))
                                Surface(color = Color(0xFF0F172A), shape = RoundedCornerShape(8.dp)) {
                                    Text(
                                        "Session PIN: ${st.sessionToken}",
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                } else if (st != null && st.state == "pending") {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFFFFBEB)),
                        border = BorderStroke(1.dp, Color(0xFFFDE68A)),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(Modifier.padding(16.dp)) {
                            Text("পেমেন্ট অনুমোদনের অপেক্ষায় আছে...", fontWeight = FontWeight.Bold, color = Color(0xFF92400E))
                            Text("TrxID: ${st.trxId} • অ্যাডমিন OK করলেই ইন্টারনেট চালু হবে।", fontSize = 13.sp)
                        }
                    }
                }
            }

            feedbackMsg?.let { (ok, msg) ->
                item {
                    Card(
                        colors = CardDefaults.cardColors(
                            containerColor = if (ok) Color(0xFFECFDF5) else Color(0xFFFEF2F2)
                        )
                    ) {
                        Text(
                            msg,
                            color = if (ok) Color(0xFF15803D) else Color(0xFFDC2626),
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            // Navigation Tabs
            item {
                TabRow(selectedTabIndex = selectedTab) {
                    Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("প্যাকেজ / রিনিউ") })
                    Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("ভাউচার") })
                    Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("রিকানেক্ট") })
                }
            }

            when (selectedTab) {
                0 -> {
                    item {
                        val pkgs = portalInfo?.packages ?: emptyList()
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("প্যাকেজ নির্বাচন করুন", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            pkgs.forEach { p ->
                                val selected = p.id == selectedPkgId
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { selectedPkgId = p.id },
                                    border = BorderStroke(if (selected) 2.dp else 1.dp, if (selected) Color(0xFF0F766E) else Color(0xFFE2E8F0)),
                                    colors = CardDefaults.cardColors(containerColor = if (selected) Color(0xFFF0FDFA) else Color.White)
                                ) {
                                    Row(
                                        Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Column(Modifier.weight(1f)) {
                                            Text(p.name, fontWeight = FontWeight.Bold)
                                            val dataLabel = if (p.dataLimitMb > 0) "${p.dataLimitMb / 1024} GB" else "আনলিমিটেড"
                                            val daysLabel = (p.durationMinutes / 1440).coerceAtLeast(1)
                                            Text("$daysLabel দিন • ${p.speedDownKbps / 1024} Mbps • $dataLabel", fontSize = 12.sp, color = Color(0xFF64748B))
                                        }
                                        Text("৳${p.priceBdt}", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp, color = Color(0xFF0F766E))
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(16.dp)) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("বিকাশ / নগদ পেমেন্ট", fontWeight = FontWeight.Bold)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    NumberCopyChip("bKash", portalInfo?.bkashNo ?: "-", context, Modifier.weight(1f))
                                    NumberCopyChip("Nagad", portalInfo?.nagadNo ?: "-", context, Modifier.weight(1f))
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(selected = payMethod == "bkash", onClick = { payMethod = "bkash" }, label = { Text("bKash") })
                                    FilterChip(selected = payMethod == "nagad", onClick = { payMethod = "nagad" }, label = { Text("Nagad") })
                                }
                                OutlinedTextField(
                                    value = phone,
                                    onValueChange = { phone = it },
                                    label = { Text("আপনার মোবাইল নম্বর") },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true
                                )
                                OutlinedTextField(
                                    value = trxId,
                                    onValueChange = { trxId = it },
                                    label = { Text("Transaction ID (TrxID)") },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true
                                )
                                Button(
                                    onClick = {
                                        prefs.edit().putString("phone", phone).apply()
                                        scope.launch {
                                            val res = if (isDemoMode && ApiClient.ENABLE_DEMO_MODE) {
                                                ApiClient.demoSubmitPayment(phone, selectedPkgId, trxId)
                                            } else {
                                                ApiClient.submitPayment(
                                                    baseUrl,
                                                    phone,
                                                    portalInfo?.clientMac ?: "",
                                                    selectedPkgId,
                                                    payMethod,
                                                    trxId
                                                )
                                            }
                                            res.onSuccess { msg ->
                                                feedbackMsg = Pair(true, msg)
                                                trxId = ""
                                                if (isDemoMode) {
                                                    userStatus = ApiClient.demoGetStatus()
                                                } else {
                                                    refreshAll()
                                                }
                                            }.onFailure {
                                                feedbackMsg = Pair(false, it.message ?: "ব্যর্থ হয়েছে")
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("পেমেন্ট সাবমিট করুন")
                                }
                            }
                        }
                    }
                }

                1 -> {
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(16.dp)) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("ভাউচার কোড দিয়ে চালু করুন", fontWeight = FontWeight.Bold)
                                OutlinedTextField(
                                    value = voucherCode,
                                    onValueChange = { voucherCode = it },
                                    label = { Text("ভাউচার কোড (FR-XXXXXX)") },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true
                                )
                                OutlinedTextField(
                                    value = phone,
                                    onValueChange = { phone = it },
                                    label = { Text("মোবাইল নম্বর (ঐচ্ছিক)") },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true
                                )
                                Button(
                                    onClick = {
                                        scope.launch {
                                            val res = if (isDemoMode && ApiClient.ENABLE_DEMO_MODE) {
                                                ApiClient.demoActivateVoucher(voucherCode)
                                            } else {
                                                ApiClient.activateVoucher(baseUrl, voucherCode, phone, portalInfo?.clientMac ?: "")
                                            }
                                            res.onSuccess { (tok, msg) ->
                                                if (tok.isNotBlank()) {
                                                    savedToken = tok
                                                    prefs.edit().putString("session_token", tok).apply()
                                                }
                                                feedbackMsg = Pair(true, msg)
                                                voucherCode = ""
                                                if (isDemoMode) {
                                                    val st = ApiClient.demoGetStatus()
                                                    userStatus = st
                                                    countdownSec = st.remainingSeconds
                                                } else {
                                                    refreshAll()
                                                }
                                            }.onFailure {
                                                feedbackMsg = Pair(false, it.message ?: "ব্যর্থ")
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("Activate ভাউচার")
                                }
                            }
                        }
                    }
                }

                2 -> {
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(16.dp)) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text("MAC বদলালে পুনরায় সংযুক্ত হোন", fontWeight = FontWeight.Bold)
                                OutlinedTextField(
                                    value = phone,
                                    onValueChange = { phone = it },
                                    label = { Text("মোবাইল নম্বর") },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true
                                )
                                OutlinedTextField(
                                    value = reconnectPin,
                                    onValueChange = { reconnectPin = it },
                                    label = { Text("Session PIN / Token") },
                                    modifier = Modifier.fillMaxWidth(),
                                    singleLine = true
                                )
                                Button(
                                    onClick = {
                                        scope.launch {
                                            val res = if (isDemoMode && ApiClient.ENABLE_DEMO_MODE) {
                                                ApiClient.demoReconnect(reconnectPin)
                                            } else {
                                                ApiClient.reconnect(baseUrl, phone, reconnectPin, portalInfo?.clientMac ?: "")
                                            }
                                            res.onSuccess { (tok, msg) ->
                                                savedToken = tok
                                                prefs.edit().putString("session_token", tok).apply()
                                                feedbackMsg = Pair(true, msg)
                                                if (isDemoMode) {
                                                    val st = ApiClient.demoGetStatus()
                                                    userStatus = st
                                                    countdownSec = st.remainingSeconds
                                                } else {
                                                    refreshAll()
                                                }
                                            }.onFailure {
                                                feedbackMsg = Pair(false, it.message ?: "রিকানেক্ট ব্যর্থ")
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text("পুনরায় কানেক্ট করুন")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showUrlDialog) {
        var tempUrl by remember { mutableStateOf(baseUrl) }
        AlertDialog(
            onDismissRequest = { showUrlDialog = false },
            title = { Text("সেটিংস ও রাউটার ঠিকানা") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (ApiClient.ENABLE_DEMO_MODE) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text("ডেমো / প্র্যাকটিস মোড", fontWeight = FontWeight.Bold)
                                Text("অন করলে রাউটার ছাড়াই ৫টি প্যাকেজ ও পেমেন্ট টেস্ট করা যাবে (ডিফল্ট OFF)", fontSize = 11.sp, color = Color(0xFF64748B))
                            }
                            Switch(
                                checked = demoSwitchEnabled,
                                onCheckedChange = { toggleDemoMode(it) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = tempUrl,
                        onValueChange = { tempUrl = it },
                        label = { Text("Router API URL") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    baseUrl = tempUrl.trim()
                    prefs.edit().putString("router_url", baseUrl).apply()
                    showUrlDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = {
                    baseUrl = ApiClient.detectGatewayBaseUrl(context)
                    prefs.edit().remove("router_url").apply()
                    showUrlDialog = false
                }) { Text("Auto Detect") }
            }
        )
    }
}

@Composable
private fun NumberCopyChip(label: String, number: String, context: Context, modifier: Modifier = Modifier) {
    OutlinedCard(
        modifier = modifier.clickable {
            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cb.setPrimaryClip(ClipData.newPlainText(label, number))
        }
    ) {
        Row(
            Modifier.padding(10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(label, fontSize = 11.sp, color = Color(0xFF64748B))
                Text(number, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
            Icon(Icons.Default.ContentCopy, contentDescription = "Copy", modifier = Modifier.size(16.dp))
        }
    }
}

private fun formatSeconds(sec: Long): String {
    if (sec <= 0) return "0 মিনিট"
    val d = sec / 86400
    val h = (sec % 86400) / 3600
    val m = (sec % 3600) / 60
    val s = sec % 60
    return if (d > 0) "${d} দিন ${h} ঘণ্টা ${m} মি"
    else if (h > 0) "${h} ঘণ্টা ${m} মি ${s} সে"
    else "${m} মি ${s} সে"
}
