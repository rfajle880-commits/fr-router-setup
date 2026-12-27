package com.frroutersetup.admin

import android.app.Activity
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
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
                AdminAppRoot()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdminAppRoot() {
    val context = LocalContext.current
    val store = remember { SecureStore(context) }
    val wgManager = remember { WireGuardManager(context) }
    val scope = rememberCoroutineScope()

    var routers by remember { mutableStateOf(store.getRouters()) }
    var selectedRouterId by remember { mutableStateOf(routers.firstOrNull()?.id) }
    var healthMap by remember { mutableStateOf<Map<String, RouterHealth>>(emptyMap()) }
    var currentTab by remember { mutableIntStateOf(0) }
    var vpnConnected by remember { mutableStateOf(wgManager.isTunnelUp()) }
    var globalMsg by remember { mutableStateOf<String?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }

    fun refreshRoutersAndHealth() {
        routers = store.getRouters()
        scope.launch {
            val results = routers.map { r ->
                async { r.id to AdminApiClient.getHealth(r) }
            }.awaitAll()
            healthMap = results.toMap()
        }
    }

    LaunchedEffect(Unit) { refreshRoutersAndHealth() }

    fun connectVpnNow() {
        val profile = store.getWgAdminProfile()
        if (profile == null) {
            globalMsg = "আগে WireGuard ট্যাব থেকে Hub ও আপনার ফোন পেয়ার করুন।"
            currentTab = 2
            return
        }
        scope.launch {
            wgManager.connect(profile)
                .onSuccess {
                    vpnConnected = true
                    globalMsg = "Remote WireGuard VPN চালু হয়েছে (${profile.assignedIpCidr})"
                    refreshRoutersAndHealth()
                }
                .onFailure {
                    globalMsg = "VPN ত্রুটি: ${it.message}"
                }
        }
    }

    val vpnPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        if (res.resultCode == Activity.RESULT_OK) {
            connectVpnNow()
        } else {
            globalMsg = "VPN অনুমতি দেওয়া হয়নি"
        }
    }

    fun toggleVpn() {
        if (vpnConnected) {
            scope.launch {
                wgManager.disconnect()
                vpnConnected = false
                globalMsg = "Remote WireGuard VPN বন্ধ করা হয়েছে"
            }
        } else {
            val permIntent = wgManager.prepareVpnPermission()
            if (permIntent != null) {
                vpnPermissionLauncher.launch(permIntent)
            } else {
                connectVpnNow()
            }
        }
    }

    val qrScannerLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        val raw = result.contents ?: return@rememberLauncherForActivityResult
        val decoded = QrUtils.decodeAdminSharePayload(raw)
        if (decoded != null) {
            store.upsertRouter(decoded)
            selectedRouterId = decoded.id
            refreshRoutersAndHealth()
            globalMsg = "নতুন রাউটার যুক্ত হয়েছে: ${decoded.name}"
        } else {
            globalMsg = "অবৈধ FR Admin QR কোড"
        }
    }

    val selectedRouter = routers.firstOrNull { it.id == selectedRouterId } ?: routers.firstOrNull()

    Scaffold(
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color(0xFF0F172A),
                    titleContentColor = Color.White
                ),
                title = {
                    Column {
                        Text("FR Router Setup - Admin", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                        Text("এফ আর রাউটার সেটআপ • আনলিমিটেড", fontSize = 11.sp, color = Color(0xFF94A3B8))
                    }
                },
                actions = {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 8.dp)) {
                        Text(
                            if (vpnConnected) "VPN ON" else "VPN",
                            color = if (vpnConnected) Color(0xFF34D399) else Color(0xFFCBD5E1),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.width(4.dp))
                        Switch(
                            checked = vpnConnected,
                            onCheckedChange = { toggleVpn() }
                        )
                    }
                }
            )
        },
        bottomBar = {
            NavigationBar {
                NavigationBarItem(
                    selected = currentTab == 0,
                    onClick = { currentTab = 0 },
                    icon = { Icon(Icons.Default.Router, contentDescription = null) },
                    label = { Text("ড্যাশবোর্ড") }
                )
                NavigationBarItem(
                    selected = currentTab == 1,
                    onClick = { currentTab = 1 },
                    icon = { Icon(Icons.Default.Tune, contentDescription = null) },
                    label = { Text("কন্ট্রোল") }
                )
                NavigationBarItem(
                    selected = currentTab == 2,
                    onClick = { currentTab = 2 },
                    icon = { Icon(Icons.Default.VpnLock, contentDescription = null) },
                    label = { Text("WireGuard") }
                )
                NavigationBarItem(
                    selected = currentTab == 3,
                    onClick = { currentTab = 3 },
                    icon = { Icon(Icons.Default.Build, contentDescription = null) },
                    label = { Text("অটো-সেটআপ") }
                )
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .background(Color(0xFFF1F5F9))
        ) {
            globalMsg?.let { msg ->
                Surface(color = Color(0xFFE0F2FE), modifier = Modifier.fillMaxWidth()) {
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(msg, color = Color(0xFF075985), fontSize = 12.sp, modifier = Modifier.weight(1f))
                        TextButton(onClick = { globalMsg = null }) { Text("OK") }
                    }
                }
            }

            when (currentTab) {
                0 -> { // Multi-Router Dashboard + Live Health Monitor
                    LazyColumn(
                        contentPadding = PaddingValues(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Button(onClick = { currentTab = 3 }, modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Default.Add, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text("SSH সেটআপ", fontSize = 12.sp)
                                }
                                OutlinedButton(
                                    onClick = {
                                        val opts = ScanOptions().apply {
                                            setPrompt("অন্য অ্যাডমিন ফোনের Share QR স্ক্যান করুন")
                                            setBeepEnabled(true)
                                        }
                                        qrScannerLauncher.launch(opts)
                                    },
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(Icons.Default.QrCodeScanner, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text("Scan QR", fontSize = 12.sp)
                                }
                                IconButton(onClick = { showAddDialog = true }) {
                                    Icon(Icons.Default.Link, contentDescription = "Add Link")
                                }
                                IconButton(onClick = { refreshRoutersAndHealth() }) {
                                    Icon(Icons.Default.Refresh, contentDescription = "Ping All")
                                }
                            }
                        }

                        if (routers.isEmpty()) {
                            item {
                                Card {
                                    Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text("কোনো রাউটার যুক্ত নেই", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                        Text(
                                            "নতুন OpenWrt রাউটার ১ ক্লিকে সেটআপ করতে 'SSH সেটআপ' বাটনে চাপুন, অথবা অন্য অ্যাডমিন ফোনের QR স্ক্যান করুন, অথবা লিংক আইকন থেকে ম্যানুয়ালি IP লিংক দিন।",
                                            fontSize = 13.sp,
                                            color = Color(0xFF475569)
                                        )
                                    }
                                }
                            }
                        }

                        items(routers, key = { it.id }) { r ->
                            val h = healthMap[r.id]
                            val isSelected = selectedRouter?.id == r.id
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        selectedRouterId = r.id
                                        currentTab = 1
                                    },
                                border = BorderStroke(if (isSelected) 2.dp else 1.dp, if (isSelected) Color(0xFF0F766E) else Color(0xFFE2E8F0)),
                                colors = CardDefaults.cardColors(containerColor = Color.White),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text(r.name + if (r.isHub) " [HUB]" else "", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                                            Text(r.baseUrl, fontSize = 12.sp, color = Color(0xFF64748B))
                                        }
                                        val online = h?.online == true
                                        Surface(
                                            color = if (online) Color(0xFFDCFCE7) else Color(0xFFFEE2E2),
                                            shape = RoundedCornerShape(999.dp)
                                        ) {
                                            Text(
                                                if (online) "ONLINE" else "OFFLINE",
                                                color = if (online) Color(0xFF15803D) else Color(0xFFDC2626),
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 11.sp,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                            )
                                        }
                                    }

                                    if (h != null && h.online) {
                                        Text(
                                            "অ্যাক্টিভ ইউজার: ${h.activeUsers} • পেন্ডিং পেমেন্ট: ${h.pendingRequests} • CPU: ${h.cpuLoad}",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        val ramUsedMb = ((h.ramTotalKb - h.ramFreeKb) / 1024).coerceAtLeast(0)
                                        val ramTotMb = (h.ramTotalKb / 1024).coerceAtLeast(1)
                                        Text(
                                            "RAM: ${ramUsedMb}/${ramTotMb} MB • Flash: ${h.flashUsedPct}%",
                                            fontSize = 12.sp,
                                            color = Color(0xFF475569)
                                        )
                                        if (h.flashWarning) {
                                            Text(
                                                "সতর্কতা: রাউটারের Flash স্টোরেজ ${h.flashUsedPct}% পূর্ণ!",
                                                color = Color(0xFFDC2626),
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.sp
                                            )
                                        }
                                    }

                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                        TextButton(onClick = {
                                            store.deleteRouter(r.id)
                                            refreshRoutersAndHealth()
                                        }) { Text("Remove", color = Color(0xFFDC2626)) }
                                        Spacer(Modifier.width(8.dp))
                                        Button(onClick = {
                                            selectedRouterId = r.id
                                            currentTab = 1
                                        }) { Text("প্রবেশ করুন") }
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> RouterWorkspaceScreen(
                    router = selectedRouter,
                    store = store,
                    onRefreshDashboard = { refreshRoutersAndHealth() }
                )

                2 -> WireGuardScreen(
                    routers = routers,
                    store = store,
                    wgManager = wgManager,
                    vpnConnected = vpnConnected,
                    onToggleVpn = { toggleVpn() }
                )

                3 -> AutoSetupScreen(
                    store = store,
                    onRouterInstalled = { entry ->
                        selectedRouterId = entry.id
                        refreshRoutersAndHealth()
                        currentTab = 1
                    }
                )
            }
        }
    }

    if (showAddDialog) {
        var name by remember { mutableStateOf("FR Router") }
        var url by remember { mutableStateOf("http://192.168.1.1:8080/api/v1") }
        var username by remember { mutableStateOf("admin") }
        var password by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            title = { Text("রাউটার লিংক যুক্ত করুন") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(name, { name = it }, label = { Text("রাউটারের নাম") }, singleLine = true)
                    OutlinedTextField(url, { url = it }, label = { Text("API URL (e.g. http://192.168.1.1:8080/api/v1)") }, singleLine = true)
                    OutlinedTextField(username, { username = it }, label = { Text("Admin Username") }, singleLine = true)
                    OutlinedTextField(password, { password = it }, label = { Text("Admin Password") }, singleLine = true)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        AdminApiClient.login(url.trim(), username.trim(), password)
                            .onSuccess { tok ->
                                val entry = RouterEntry(
                                    id = "r_" + System.currentTimeMillis(),
                                    name = name.trim(),
                                    baseUrl = url.trim(),
                                    apiToken = tok
                                )
                                store.upsertRouter(entry)
                                selectedRouterId = entry.id
                                refreshRoutersAndHealth()
                                showAddDialog = false
                                globalMsg = "${entry.name} যুক্ত হয়েছে!"
                            }
                            .onFailure {
                                globalMsg = "লগইন ব্যর্থ: ${it.message}"
                            }
                    }
                }) { Text("Connect & Save") }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("Cancel") } }
        )
    }
}
