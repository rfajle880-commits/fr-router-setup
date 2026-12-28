package com.frroutersetup.admin

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONObject

data class CompatModel(
    val id: String,
    val brand: String,
    val model: String,
    val arch: String,
    val flashMb: Int,
    val ramMb: Int,
    val status: String,
    val supportsCustomBin: Boolean,
    val customBinName: String,
    val notes: String
)

@Composable
fun AutoSetupScreen(
    store: SecureStore,
    onRouterInstalled: (RouterEntry) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var modeTab by remember { mutableIntStateOf(0) }
    var routerName by remember { mutableStateOf("FR Router - New") }
    var hostIp by remember { mutableStateOf("192.168.1.1") }
    var sshPassword by remember { mutableStateOf("") }
    var adminUser by remember { mutableStateOf("admin") }
    var adminPass by remember { mutableStateOf("") }
    var installing by remember { mutableStateOf(false) }
    var installLogs by remember { mutableStateOf<List<String>>(emptyList()) }

    var searchQuery by remember { mutableStateOf("") }
    val compatModels = remember {
        runCatching {
            val raw = context.assets.open("router_bundle/compat/router-models.json").bufferedReader().use { it.readText() }
            val arr = JSONObject(raw).getJSONArray("models")
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                CompatModel(
                    id = o.optString("id"),
                    brand = o.optString("brand"),
                    model = o.optString("model"),
                    arch = o.optString("arch"),
                    flashMb = o.optInt("flash_mb"),
                    ramMb = o.optInt("ram_mb"),
                    status = o.optString("status"),
                    supportsCustomBin = o.optBoolean("supports_fr_custom_bin", false),
                    customBinName = o.optString("custom_bin_name"),
                    notes = o.optString("notes")
                )
            }
        }.getOrElse { emptyList() }
    }

    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = modeTab) {
            Tab(selected = modeTab == 0, onClick = { modeTab = 0 }, text = { Text("SSH অটো-সেটআপ") })
            Tab(selected = modeTab == 1, onClick = { modeTab = 1 }, text = { Text("কম্প্যাটিবিলিটি চেকার") })
        }

        if (modeTab == 0) {
            LazyColumn(
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    Card {
                        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("One-Click New Router Auto-Installer (Automation 1)", fontWeight = FontWeight.Bold)
                            Text("নতুন OpenWrt রাউটারের ওয়াইফাই/LAN-এ যুক্ত হয়ে নিচের তথ্য দিয়ে বাটন চাপুন — কোনো কোডিং ছাড়াই সব সেটআপ হয়ে যাবে।", fontSize = 12.sp, color = Color(0xFF64748B))
                            OutlinedTextField(routerName, { routerName = it }, label = { Text("রাউটারের নাম (যেমন: বাজার জোন)") }, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(hostIp, { hostIp = it }, label = { Text("রাউটার IP (যেমন: 192.168.1.1)") }, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(sshPassword, { sshPassword = it }, label = { Text("OpenWrt Root SSH Password") }, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(adminUser, { adminUser = it }, label = { Text("নতুন Super Admin Username") }, modifier = Modifier.fillMaxWidth())
                            OutlinedTextField(adminPass, { adminPass = it }, label = { Text("নতুন Super Admin Password") }, modifier = Modifier.fillMaxWidth())

                            var formError by remember { mutableStateOf<String?>(null) }
                            formError?.let { err ->
                                Text(err, color = Color(0xFFDC2626), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Button(
                                enabled = !installing,
                                onClick = {
                                    when {
                                        routerName.isBlank() -> formError = "রাউটারের নাম লিখুন"
                                        hostIp.isBlank() -> formError = "রাউটারের IP (যেমন 192.168.1.1) লিখুন"
                                        sshPassword.isBlank() -> formError = "OpenWrt Root SSH পাসওয়ার্ড লিখুন (না থাকলে রাউটারে পাসওয়ার্ড সেট করুন)"
                                        adminUser.isBlank() -> formError = "নতুন Super Admin ইউজারনেম লিখুন"
                                        adminPass.length < 4 -> formError = "নতুন Super Admin পাসওয়ার্ড কমপক্ষে ৪ অক্ষরের দিন"
                                        else -> {
                                            formError = null
                                            installing = true
                                            installLogs = listOf("Starting SSH Auto-Installer...")
                                            scope.launch {
                                                val res = SshInstaller.installRouter(
                                                    context = context,
                                                    routerName = routerName.trim(),
                                                    hostIp = hostIp.trim(),
                                                    sshPassword = sshPassword,
                                                    adminUsername = adminUser.trim(),
                                                    adminPassword = adminPass
                                                ) { line ->
                                                    installLogs = installLogs + line
                                                }
                                                installing = false
                                                if (res.ok && res.routerEntry != null) {
                                                    store.upsertRouter(res.routerEntry)
                                                    onRouterInstalled(res.routerEntry)
                                                }
                                            }
                                        }
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(if (installing) "ইন্সটল চলছে..." else "১ ক্লিকে অটো-সেটআপ শুরু করুন")
                            }
                        }
                    }
                }

                if (installLogs.isNotEmpty()) {
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF0F172A))) {
                            Column(Modifier.padding(12.dp)) {
                                Text("Live Install Progress:", color = Color(0xFF38BDF8), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Spacer(Modifier.height(6.dp))
                                installLogs.forEach { l ->
                                    Text(l, color = Color(0xFFE2E8F0), fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                                }
                            }
                        }
                    }
                }
            }
        } else {
            val filtered = compatModels.filter {
                searchQuery.isBlank() ||
                    it.model.contains(searchQuery, ignoreCase = true) ||
                    it.brand.contains(searchQuery, ignoreCase = true)
            }
            LazyColumn(
                contentPadding = PaddingValues(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        label = { Text("রাউটার মডেল খুঁজুন (যেমন: C6, MT3000, WR841N)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                items(filtered, key = { it.id }) { m ->
                    val bgColor = when (m.status) {
                        "recommended", "compatible" -> Color(0xFFECFDF5)
                        "warning" -> Color(0xFFFFFBEB)
                        else -> Color(0xFFFEF2F2)
                    }
                    val statusColor = when (m.status) {
                        "recommended", "compatible" -> Color(0xFF065F46)
                        "warning" -> Color(0xFF92400E)
                        else -> Color(0xFFDC2626)
                    }
                    Card(colors = CardDefaults.cardColors(containerColor = bgColor)) {
                        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text("${m.brand} ${m.model}", fontWeight = FontWeight.Bold)
                            Text(
                                "Flash: ${m.flashMb} MB • RAM: ${m.ramMb} MB • Arch: ${m.arch} • [${m.status.uppercase()}]",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = statusColor
                            )
                            Text(m.notes, fontSize = 12.sp)
                            if (m.supportsCustomBin) {
                                Text("Custom Factory Image: ${m.customBinName}", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}
