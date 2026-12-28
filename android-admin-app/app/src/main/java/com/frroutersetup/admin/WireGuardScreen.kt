package com.frroutersetup.admin

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

@Composable
fun WireGuardScreen(
    routers: List<RouterEntry>,
    store: SecureStore,
    wgManager: WireGuardManager,
    vpnConnected: Boolean,
    onToggleVpn: () -> Unit,
    onNavigateTab: (Int) -> Unit = {},
    onRoutersUpdated: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val hubRouter = routers.firstOrNull { it.isHub } ?: routers.firstOrNull()
    var selectedHubId by remember(routers) { mutableStateOf(hubRouter?.id ?: "") }
    var hubEndpointHost by remember { mutableStateOf(hubRouter?.hubPublicEndpoint?.substringBefore(":") ?: "") }
    var hubPort by remember { mutableStateOf("51820") }
    var spokeRouterId by remember { mutableStateOf("") }
    var newPhoneLabel by remember { mutableStateOf("") }
    var livePeers by remember { mutableStateOf<List<WgLivePeer>>(emptyList()) }
    var msgBanner by remember { mutableStateOf<String?>(null) }
    var exportedConf by remember { mutableStateOf<String?>(null) }
    var exportedQr by remember { mutableStateOf<Bitmap?>(null) }
    var showImportConfDialog by remember { mutableStateOf(false) }

    val currentHub = routers.firstOrNull { it.id == selectedHubId }

    fun refreshPeers() {
        val h = currentHub ?: return
        scope.launch {
            AdminApiClient.getWgStatus(h).onSuccess { livePeers = it }
        }
    }

    LaunchedEffect(selectedHubId) { refreshPeers() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1-Click VPN Toggle Card
        item {
            Card(colors = CardDefaults.cardColors(containerColor = if (vpnConnected) Color(0xFFECFDF5) else Color(0xFFF8FAFC))) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("Remote VPN (WireGuard)", fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                        val profile = store.getWgAdminProfile()
                        Text(
                            if (vpnConnected) "Connected • ${profile?.assignedIpCidr ?: ""}" else "Disconnected • মোবাইল ডাটায় সব রাউটারে ঢুকতে অন করুন",
                            fontSize = 12.sp,
                            color = Color(0xFF475569)
                        )
                    }
                    Switch(checked = vpnConnected, onCheckedChange = { onToggleVpn() })
                }
            }
        }

        msgBanner?.let { m ->
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFE0F2FE))) {
                    Text(m, color = Color(0xFF075985), modifier = Modifier.padding(12.dp), fontSize = 13.sp)
                }
            }
        }

        // Import .conf Option for 2nd Admin Phone
        item {
            OutlinedButton(
                onClick = { showImportConfDialog = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.VpnKey, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("আগে থেকে থাকা WireGuard .conf পেস্ট / ইমপোর্ট করুন")
            }
        }

        // Hub Router Auto-Setup
        item {
            Card {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("১. মেইন হাব রাউটার অটো-সেটআপ (Real IP)", fontWeight = FontWeight.Bold)
                    if (routers.isEmpty()) {
                        Text("আগে ড্যাশবোর্ড বা অটো-সেটআপ থেকে অন্তত ১টি রাউটার যুক্ত করুন।", fontSize = 13.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = { onNavigateTab(0) }, modifier = Modifier.weight(1f)) {
                                Text("ড্যাশবোর্ডে যান", fontSize = 12.sp)
                            }
                            OutlinedButton(onClick = { onNavigateTab(3) }, modifier = Modifier.weight(1f)) {
                                Text("SSH সেটআপ", fontSize = 12.sp)
                            }
                        }
                    } else {
                        routers.forEach { r ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = selectedHubId == r.id, onClick = { selectedHubId = r.id })
                                Text("${r.name} (${r.baseUrl})${if (r.isHub) " [HUB]" else ""}", fontSize = 13.sp)
                            }
                        }
                        OutlinedTextField(
                            value = hubEndpointHost,
                            onValueChange = { hubEndpointHost = it },
                            label = { Text("Hub Public Real IP / DDNS") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = hubPort,
                            onValueChange = { hubPort = it },
                            label = { Text("WireGuard UDP Port (Default 51820)") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        Button(
                            onClick = {
                                val target = currentHub
                                if (target == null) {
                                    msgBanner = "আগে ড্যাশবোর্ড থেকে একটি রাউটার যুক্ত করুন"
                                    return@Button
                                }
                                if (hubEndpointHost.isBlank()) {
                                    msgBanner = "হাব রাউটারের Public Real IP বা DDNS ডোমেইন লিখুন"
                                    return@Button
                                }
                                scope.launch {
                                    val keys = wgManager.generateKeyPair()
                                    val port = hubPort.toIntOrNull() ?: 51820
                                    AdminApiClient.setupWgHub(target, keys.privateKey, keys.publicKey, hubEndpointHost.trim(), port)
                                        .onSuccess {
                                            store.upsertRouter(
                                                target.copy(
                                                    isHub = true,
                                                    wgIp = "10.8.0.1",
                                                    hubPublicKey = keys.publicKey,
                                                    hubPublicEndpoint = "${hubEndpointHost.trim()}:$port"
                                                )
                                            )
                                            onRoutersUpdated()
                                            msgBanner = "হাব রাউটার (${target.name}) wg0 10.8.0.1/24 চালু হয়েছে!"
                                            refreshPeers()
                                        }
                                        .onFailure { msgBanner = it.message }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Setup Hub Router (wg0 + UDP 51820)") }
                    }
                }
            }
        }

        // Auto-Pair Sub-Router (Spoke)
        item {
            Card {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("২. নতুন সাব-রাউটার অটো-পেয়ারিং (Auto-IP 10.8.0.x)", fontWeight = FontWeight.Bold)
                    val nonHubs = routers.filter { it.id != selectedHubId }
                    if (nonHubs.isEmpty() || currentHub?.hubPublicKey.isNullOrBlank()) {
                        Text("আগে হাব সেটআপ করুন এবং অন্য রাউটার যুক্ত করুন।", fontSize = 12.sp, color = Color(0xFF64748B))
                    } else {
                        nonHubs.forEach { sr ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = spokeRouterId == sr.id, onClick = { spokeRouterId = sr.id })
                                Text("${sr.name} (${sr.baseUrl})", fontSize = 13.sp)
                            }
                        }
                        Button(
                            onClick = {
                                val hub = currentHub ?: return@Button
                                val spoke = nonHubs.firstOrNull { it.id == spokeRouterId } ?: return@Button
                                scope.launch {
                                    val keys = wgManager.generateKeyPair()
                                    val existing = store.getWgPeers().map { it.ipCidr } + livePeers.map { it.allowedIps }
                                    val nextCidr = wgManager.nextAvailableIpCidr(existing)
                                    val nextIp = nextCidr.substringBefore("/")
                                    val endpointParts = hub.hubPublicEndpoint.split(":")
                                    val hHost = endpointParts.getOrNull(0) ?: hubEndpointHost.trim()
                                    val hPort = endpointParts.getOrNull(1)?.toIntOrNull() ?: 51820

                                    // 1. Add spoke peer to Hub
                                    val pRes = AdminApiClient.addWgPeer(hub, keys.publicKey, nextCidr, spoke.name)
                                    if (pRes.isFailure) {
                                        msgBanner = pRes.exceptionOrNull()?.message
                                        return@launch
                                    }
                                    // 2. Configure Spoke router
                                    val sRes = AdminApiClient.setupWgSpoke(spoke, keys.privateKey, "$nextIp/24", hub.hubPublicKey, hHost, hPort)
                                    if (sRes.isFailure) {
                                        msgBanner = sRes.exceptionOrNull()?.message
                                        return@launch
                                    }
                                    // 3. Save peer & remote WG API URL
                                    val peers = store.getWgPeers().toMutableList()
                                    peers.add(WgPeerRecord(spoke.name, "router", keys.publicKey, nextCidr))
                                    store.saveWgPeers(peers)
                                    store.upsertRouter(spoke.copy(wgIp = nextIp, baseUrl = "http://$nextIp:8080/api/v1"))
                                    msgBanner = "সাব-রাউটার ${spoke.name} অটো-পেয়ার হয়ে http://$nextIp:8080 সেভ হয়েছে!"
                                    refreshPeers()
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Auto-Pair Selected Sub-Router") }
                    }
                }
            }
        }

        // Auto-Pair Unlimited Admin Phone + QR / .conf Export
        item {
            Card {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("৩. অ্যাডমিন ফোন অটো-পেয়ারিং ও QR/.conf এক্সপোর্ট", fontWeight = FontWeight.Bold)
                    OutlinedTextField(
                        value = newPhoneLabel,
                        onValueChange = { newPhoneLabel = it },
                        label = { Text("ফোন/অ্যাডমিনের নাম (যেমন: Admin-2)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                val hub = currentHub
                                if (hub == null) {
                                    msgBanner = "আগে ড্যাশবোর্ডে রাউটার যুক্ত করে ১ নম্বরে Hub সেটআপ করুন।"
                                    return@Button
                                }
                                if (hub.hubPublicKey.isBlank() || hub.hubPublicEndpoint.isBlank()) {
                                    msgBanner = "আগে উপরের '১. মেইন হাব রাউটার অটো-সেটআপ' সম্পন্ন করুন।"
                                    return@Button
                                }
                                scope.launch {
                                    val keys = wgManager.generateKeyPair()
                                    val existing = store.getWgPeers().map { it.ipCidr } + livePeers.map { it.allowedIps }
                                    val nextCidr = wgManager.nextAvailableIpCidr(existing)
                                    val label = newPhoneLabel.ifBlank { "AdminPhone-${existing.size + 2}" }

                                    AdminApiClient.addWgPeer(hub, keys.publicKey, nextCidr, label)
                                        .onSuccess {
                                            val profile = WgAdminProfile(
                                                privateKey = keys.privateKey,
                                                publicKey = keys.publicKey,
                                                assignedIpCidr = nextCidr,
                                                hubPublicKey = hub.hubPublicKey,
                                                hubEndpoint = hub.hubPublicEndpoint
                                            )
                                            // If current phone has no profile yet, save as this phone's active VPN profile
                                            if (store.getWgAdminProfile() == null) {
                                                store.saveWgAdminProfile(profile)
                                            }
                                            val peers = store.getWgPeers().toMutableList()
                                            peers.add(WgPeerRecord(label, "admin_phone", keys.publicKey, nextCidr))
                                            store.saveWgPeers(peers)

                                            val conf = wgManager.buildClientConfigText(profile)
                                            exportedConf = conf
                                            exportedQr = QrUtils.generateQrBitmap(conf)
                                            newPhoneLabel = ""
                                            msgBanner = "$label ($nextCidr) হাব রাউটারে যুক্ত হয়েছে!"
                                            refreshPeers()
                                        }
                                        .onFailure { msgBanner = it.message }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.VpnKey, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text("Pair New Phone")
                        }
                        OutlinedButton(
                            onClick = {
                                val prof = store.getWgAdminProfile()
                                if (prof == null) {
                                    msgBanner = "কোনো সেভড প্রোফাইল নেই"
                                } else {
                                    val conf = wgManager.buildClientConfigText(prof)
                                    exportedConf = conf
                                    exportedQr = QrUtils.generateQrBitmap(conf)
                                }
                            }
                        ) {
                            Icon(Icons.Default.QrCode2, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("My QR")
                        }
                    }
                }
            }
        }

        // Live WireGuard Peers Manager
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("WireGuard Peers (${livePeers.size})", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                TextButton(onClick = { refreshPeers() }) { Text("Refresh") }
            }
        }

        items(livePeers, key = { it.publicKey }) { p ->
            Card {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "${p.allowedIps} • ${if (p.online) "ONLINE" else "OFFLINE"}",
                            fontWeight = FontWeight.Bold,
                            color = if (p.online) Color(0xFF15803D) else Color(0xFF64748B)
                        )
                        Text("Key: ${p.publicKey.take(16)}...", fontSize = 11.sp)
                        Text(
                            "RX: ${p.rxBytes / 1024} KB • TX: ${p.txBytes / 1024} KB • HS: ${p.latestHandshake}",
                            fontSize = 11.sp,
                            color = Color(0xFF475569)
                        )
                    }
                    OutlinedButton(onClick = {
                        val hub = currentHub ?: return@OutlinedButton
                        scope.launch {
                            AdminApiClient.revokeWgPeer(hub, p.publicKey)
                                .onSuccess {
                                    msgBanner = "Peer অ্যাক্সেস বাতিল করা হয়েছে"
                                    refreshPeers()
                                }
                                .onFailure { msgBanner = it.message }
                        }
                    }) { Text("Revoke") }
                }
            }
        }
    }

    if (exportedConf != null && exportedQr != null) {
        AlertDialog(
            onDismissRequest = { exportedConf = null; exportedQr = null },
            title = { Text("WireGuard Config & QR") },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(bitmap = exportedQr!!.asImageBitmap(), contentDescription = "WG QR", modifier = Modifier.size(210.dp))
                    Spacer(Modifier.height(8.dp))
                    Text(exportedConf!!, fontSize = 11.sp)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "fr-router.conf")
                        putExtra(Intent.EXTRA_TEXT, exportedConf!!)
                    }
                    context.startActivity(Intent.createChooser(intent, "Share .conf"))
                }) {
                    Icon(Icons.Default.Share, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("Share .conf")
                }
            },
            dismissButton = {
                TextButton(onClick = { exportedConf = null; exportedQr = null }) { Text("Close") }
            }
        )
    }

    if (showImportConfDialog) {
        var confText by remember { mutableStateOf("") }
        var confErr by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showImportConfDialog = false },
            title = { Text("WireGuard .conf ইমপোর্ট করুন") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("অন্য অ্যাডমিন ফোন থেকে পাওয়া [Interface] ও [Peer] টেক্সট এখানে পেস্ট করুন:", fontSize = 12.sp)
                    OutlinedTextField(
                        value = confText,
                        onValueChange = { confText = it; confErr = null },
                        label = { Text("[Interface] ... [Peer] ...") },
                        minLines = 5,
                        maxLines = 8,
                        modifier = Modifier.fillMaxWidth()
                    )
                    confErr?.let { Text(it, color = Color(0xFFDC2626), fontSize = 12.sp) }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val parsed = wgManager.parseIniProfile(confText)
                    if (parsed == null) {
                        confErr = "সঠিক WireGuard .conf ফরম্যাট নয় (PrivateKey, PublicKey ও Endpoint থাকতে হবে)।"
                    } else {
                        store.saveWgAdminProfile(parsed)
                        showImportConfDialog = false
                        msgBanner = "WireGuard প্রোফাইল সেভ হয়েছে (${parsed.assignedIpCidr}) — এখন VPN অন করতে পারবেন!"
                    }
                }) { Text("Save Profile") }
            },
            dismissButton = {
                TextButton(onClick = { showImportConfDialog = false }) { Text("Cancel") }
            }
        )
    }
}
