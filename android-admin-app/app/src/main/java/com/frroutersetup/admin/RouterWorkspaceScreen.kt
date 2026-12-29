package com.frroutersetup.admin

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.OpenInBrowser
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Share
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
import kotlin.math.roundToInt

private fun calcAutoPrice(monthlyBill: Int, days: Int): Int {
    if (monthlyBill <= 0 || days <= 0) return 0
    return ((monthlyBill.toDouble() / 30.0) * days).roundToInt().coerceAtLeast(1)
}

@Composable
fun RouterWorkspaceScreen(
    router: RouterEntry?,
    store: SecureStore,
    onRefreshDashboard: () -> Unit
) {
    if (router == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("ড্যাশবোর্ড থেকে একটি রাউটার সিলেক্ট করুন।")
        }
        return
    }

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var subTab by remember { mutableIntStateOf(0) }
    var requests by remember { mutableStateOf<List<PayRequestItem>>(emptyList()) }
    var users by remember { mutableStateOf<List<UserItem>>(emptyList()) }
    var packages by remember { mutableStateOf<List<PkgItem>>(emptyList()) }
    var admins by remember { mutableStateOf<List<AdminItem>>(emptyList()) }
    var generatedVouchers by remember { mutableStateOf<List<String>>(emptyList()) }
    var statusBanner by remember { mutableStateOf<String?>(null) }
    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var qrTitle by remember { mutableStateOf("") }

    fun loadWorkspaceData() {
        scope.launch {
            AdminApiClient.getRequests(router, "pending").onSuccess { requests = it }
            AdminApiClient.getUsers(router).onSuccess { users = it }
            AdminApiClient.getPackages(router).onSuccess { packages = it }
            AdminApiClient.getAdmins(router).onSuccess { admins = it }
        }
    }

    LaunchedEffect(router.id) { loadWorkspaceData() }

    Column(Modifier.fillMaxSize()) {
        Surface(color = Color(0xFF0F172A), modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Text(router.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                Text(router.baseUrl, color = Color(0xFF94A3B8), fontSize = 12.sp)
            }
        }

        ScrollableTabRow(selectedTabIndex = subTab, edgePadding = 8.dp) {
            Tab(selected = subTab == 0, onClick = { subTab = 0 }, text = { Text("পেমেন্ট (${requests.size})") })
            Tab(selected = subTab == 1, onClick = { subTab = 1 }, text = { Text("ইউজার (${users.size})") })
            Tab(selected = subTab == 2, onClick = { subTab = 2 }, text = { Text("ভাউচার") })
            Tab(selected = subTab == 3, onClick = { subTab = 3 }, text = { Text("প্যাকেজ/বিলিং") })
            Tab(selected = subTab == 4, onClick = { subTab = 4 }, text = { Text("নেটওয়ার্ক/LuCI") })
            Tab(selected = subTab == 5, onClick = { subTab = 5 }, text = { Text("অ্যাডমিন ও ক্লোন") })
        }

        statusBanner?.let { msg ->
            Surface(color = Color(0xFFECFDF5), modifier = Modifier.fillMaxWidth()) {
                Text(msg, color = Color(0xFF065F46), fontSize = 13.sp, modifier = Modifier.padding(10.dp))
            }
        }

        when (subTab) {
            0 -> { // Pending Payments
                LazyColumn(
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (requests.isEmpty()) {
                        item { Text("কোনো পেন্ডিং পেমেন্ট নেই।", modifier = Modifier.padding(16.dp)) }
                    }
                    items(requests, key = { it.id }) { req ->
                        Card(shape = RoundedCornerShape(14.dp)) {
                            Column(Modifier.padding(14.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("${req.method.uppercase()} • ৳${req.priceBdt}", fontWeight = FontWeight.Bold)
                                    Text("TrxID: ${req.trxId}", fontWeight = FontWeight.ExtraBold, color = Color(0xFF0F766E))
                                }
                                Text("মোবাইল: ${req.phone} • MAC: ${req.macAddress}", fontSize = 12.sp)
                                Text("প্যাকেজ: ${req.packageName}", fontSize = 13.sp, color = Color(0xFF475569))
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = {
                                            scope.launch {
                                                AdminApiClient.approveRequest(router, req.id)
                                                    .onSuccess {
                                                        statusBanner = it
                                                        loadWorkspaceData()
                                                        onRefreshDashboard()
                                                    }
                                                    .onFailure { statusBanner = it.message }
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) { Text("OK (Approve)") }
                                    OutlinedButton(
                                        onClick = {
                                            scope.launch {
                                                AdminApiClient.rejectRequest(router, req.id)
                                                    .onSuccess {
                                                        statusBanner = it
                                                        loadWorkspaceData()
                                                        onRefreshDashboard()
                                                    }
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) { Text("Reject") }
                                }
                            }
                        }
                    }
                }
            }

            1 -> { // Users Management
                LazyColumn(
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(users, key = { it.id }) { u ->
                        var editDown by remember(u.id) { mutableStateOf((u.speedDownKbps / 1024).coerceAtLeast(1).toString()) }
                        Card(shape = RoundedCornerShape(14.dp)) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                    Text("${u.phone} (${u.sessionToken})", fontWeight = FontWeight.Bold)
                                    Badge { Text(u.status.uppercase()) }
                                }
                                Text(
                                    "${u.packageName} • Down ${u.speedDownKbps / 1024}M • Used ${u.dataUsedMb}MB • বাকি ${u.remainingSeconds / 60} মি",
                                    fontSize = 12.sp
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    OutlinedTextField(
                                        value = editDown,
                                        onValueChange = { editDown = it },
                                        label = { Text("Mbps") },
                                        modifier = Modifier.width(86.dp),
                                        singleLine = true
                                    )
                                    Button(onClick = {
                                        val kbps = (editDown.toIntOrNull() ?: 5) * 1024
                                        scope.launch {
                                            AdminApiClient.controlUser(router, u.id, "update", downKbps = kbps, upKbps = kbps / 2, addMinutes = 60)
                                                .onSuccess { statusBanner = "স্পিড ও +৬০ মিনিট আপডেট হয়েছে"; loadWorkspaceData() }
                                        }
                                    }) { Text("+1h/Speed") }
                                    OutlinedButton(onClick = {
                                        val act = if (u.status == "blocked") "unblock" else "block"
                                        scope.launch {
                                            AdminApiClient.controlUser(router, u.id, act)
                                                .onSuccess { statusBanner = "স্ট্যাটাস: $act"; loadWorkspaceData() }
                                        }
                                    }) {
                                        Text(if (u.status == "blocked") "Unblock" else "Block")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            2 -> { // Bulk Voucher Generator (1, 7, 15, 30 days synced with router & monthly base bill)
                var monthlyBillText by remember(router.id, subTab) {
                    mutableStateOf(store.getMonthlyBaseBill(router.id).toString())
                }
                val monthlyBill = monthlyBillText.toIntOrNull() ?: store.getMonthlyBaseBill(router.id)
                val voucherDayPresets = listOf(1, 7, 15, 30)

                var selectedDays by remember { mutableIntStateOf(1) }
                var vDaysText by remember { mutableStateOf("1") }
                var vPriceText by remember(router.id, packages) {
                    val existing1 = packages.firstOrNull { it.durationMinutes == 1440 }
                    mutableStateOf((existing1?.priceBdt ?: calcAutoPrice(monthlyBill, 1)).toString())
                }
                var countText by remember { mutableStateOf("10") }

                LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        Card {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("বাল্ক ভাউচার অটো-জেনারেটর", fontWeight = FontWeight.Bold)
                                OutlinedTextField(
                                    value = monthlyBillText,
                                    onValueChange = { txt ->
                                        monthlyBillText = txt
                                        val bill = txt.toIntOrNull()
                                        val d = vDaysText.toIntOrNull()
                                        if (bill != null && bill > 0 && d != null) {
                                            store.setMonthlyBaseBill(router.id, bill)
                                            vPriceText = calcAutoPrice(bill, d).toString()
                                        }
                                    },
                                    label = { Text("মাসিক মূল বিল (৩০ দিনের দাম ৳)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )

                                Text("প্যাকেজ নির্বাচন করুন (১, ৭, ১৫ ও ৩০ দিন):", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                voucherDayPresets.forEach { days ->
                                    val existing = packages.firstOrNull { it.durationMinutes == days * 1440 }
                                    val displayPrice = existing?.priceBdt ?: calcAutoPrice(monthlyBill, days)
                                    val selected = selectedDays == days
                                    Card(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                selectedDays = days
                                                vDaysText = days.toString()
                                                vPriceText = displayPrice.toString()
                                            },
                                        border = BorderStroke(
                                            if (selected) 2.dp else 1.dp,
                                            if (selected) Color(0xFF0F766E) else Color(0xFFE2E8F0)
                                        ),
                                        colors = CardDefaults.cardColors(
                                            containerColor = if (selected) Color(0xFFF0FDFA) else Color.White
                                        )
                                    ) {
                                        Row(
                                            Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                RadioButton(
                                                    selected = selected,
                                                    onClick = {
                                                        selectedDays = days
                                                        vDaysText = days.toString()
                                                        vPriceText = displayPrice.toString()
                                                    }
                                                )
                                                Column {
                                                    Text("$days দিন প্যাক", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                                    if (existing != null) {
                                                        Text(existing.name, fontSize = 11.sp, color = Color(0xFF64748B))
                                                    }
                                                }
                                            }
                                            Text("৳$displayPrice", fontWeight = FontWeight.ExtraBold, color = Color(0xFF0F766E), fontSize = 15.sp)
                                        }
                                    }
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = vDaysText,
                                        onValueChange = { txt ->
                                            vDaysText = txt
                                            val d = txt.toIntOrNull()
                                            if (d != null && d > 0) {
                                                selectedDays = d
                                                vPriceText = calcAutoPrice(monthlyBill, d).toString()
                                            }
                                        },
                                        label = { Text("মেয়াদ (দিন)") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(
                                        value = vPriceText,
                                        onValueChange = { vPriceText = it },
                                        label = { Text("দাম (৳) [অটো/ম্যানুয়াল]") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                }

                                OutlinedTextField(
                                    value = countText,
                                    onValueChange = { countText = it },
                                    label = { Text("ভাউচার সংখ্যা (যেমন: 10, 50, 100)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(
                                    onClick = {
                                        val days = (vDaysText.toIntOrNull() ?: 1).coerceAtLeast(1)
                                        val price = (vPriceText.toIntOrNull() ?: calcAutoPrice(monthlyBill, days)).coerceAtLeast(1)
                                        val mins = days * 1440
                                        val cnt = countText.toIntOrNull() ?: 10
                                        scope.launch {
                                            val match = packages.firstOrNull { it.durationMinutes == mins }
                                            var targetPkgId = match?.id
                                            if (match == null) {
                                                val addRes = AdminApiClient.addPackage(
                                                    router, "$days দিন ভাউচার প্যাক", mins, 10240, 4096, 0, price
                                                )
                                                if (addRes.isFailure) {
                                                    statusBanner = addRes.exceptionOrNull()?.message
                                                    return@launch
                                                }
                                                val fresh = AdminApiClient.getPackages(router).getOrNull().orEmpty()
                                                packages = fresh
                                                targetPkgId = fresh.lastOrNull { it.durationMinutes == mins }?.id ?: fresh.lastOrNull()?.id
                                            } else if (match.priceBdt != price) {
                                                AdminApiClient.updatePackage(
                                                    router, match.id, match.name, mins,
                                                    match.speedDownKbps, match.speedUpKbps, match.dataLimitMb, price
                                                )
                                                packages = AdminApiClient.getPackages(router).getOrNull().orEmpty()
                                            }
                                            if (targetPkgId == null) {
                                                statusBanner = "প্যাকেজ পাওয়া যায়নি"
                                                return@launch
                                            }
                                            AdminApiClient.generateVouchers(router, targetPkgId, cnt)
                                                .onSuccess {
                                                    generatedVouchers = it
                                                    statusBanner = "$days দিন (৳$price) মেয়াদের ${it.size}টি ভাউচার তৈরি হয়েছে!"
                                                }
                                                .onFailure { statusBanner = it.message }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("ভাউচার তৈরি করুন") }
                            }
                        }
                    }
                    if (generatedVouchers.isNotEmpty()) {
                        item {
                            Card {
                                Column(Modifier.padding(14.dp)) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("তৈরিকৃত কোড (${generatedVouchers.size})", fontWeight = FontWeight.Bold)
                                        IconButton(onClick = {
                                            val txt = generatedVouchers.joinToString("\n")
                                            val intent = Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_TEXT, "FR Router Setup Vouchers (${router.name}):\n$txt")
                                            }
                                            context.startActivity(Intent.createChooser(intent, "Share Vouchers"))
                                        }) {
                                            Icon(Icons.Default.Share, contentDescription = "Export")
                                        }
                                    }
                                    Text(generatedVouchers.joinToString("  •  "), fontSize = 13.sp)
                                }
                            }
                        }
                    }
                }
            }

            3 -> { // Packages & Billing (Bulk Monthly Recalc + Package List w/ Delete + Add Form)
                var rName by remember(router.id) { mutableStateOf(router.name) }
                var bkash by remember { mutableStateOf("01700000000") }
                var nagad by remember { mutableStateOf("01800000000") }
                var monthlyBillText by remember(router.id) {
                    mutableStateOf(store.getMonthlyBaseBill(router.id).toString())
                }
                var pkgName by remember { mutableStateOf("১ দিন প্যাক") }
                var pkgDays by remember { mutableStateOf("1") }
                var pkgMbps by remember { mutableStateOf("10") }
                var pkgDataMb by remember { mutableStateOf("0") }
                var pkgPrice by remember {
                    mutableStateOf(calcAutoPrice(store.getMonthlyBaseBill(router.id), 1).toString())
                }
                var pkgToDelete by remember { mutableStateOf<PkgItem?>(null) }
                var updatingAll by remember { mutableStateOf(false) }

                LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        Card {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("বিকাশ / নগদ ও রাউটার নাম", fontWeight = FontWeight.Bold)
                                OutlinedTextField(rName, { rName = it }, label = { Text("Router Name") }, modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(bkash, { bkash = it }, label = { Text("bKash Number") }, modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(nagad, { nagad = it }, label = { Text("Nagad Number") }, modifier = Modifier.fillMaxWidth())
                                Button(
                                    onClick = {
                                        scope.launch {
                                            AdminApiClient.updateBilling(router, rName, bkash, nagad)
                                                .onSuccess { statusBanner = it }
                                                .onFailure { statusBanner = it.message }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("বিলিং সেটিংস সেভ করুন") }
                            }
                        }
                    }

                    // Monthly Base Bill Bulk Price Updater
                    item {
                        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFF0FDFA))) {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("মাসিক বিল অনুযায়ী সব প্যাকেজের দাম পরিবর্তন", fontWeight = FontWeight.Bold)
                                OutlinedTextField(
                                    value = monthlyBillText,
                                    onValueChange = { txt ->
                                        monthlyBillText = txt
                                        val bill = txt.toIntOrNull()
                                        val d = pkgDays.toIntOrNull()
                                        if (bill != null && d != null) {
                                            pkgPrice = calcAutoPrice(bill, d).toString()
                                        }
                                    },
                                    label = { Text("মাসিক মূল বিল (৩০ দিনের দাম ৳)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(
                                    enabled = !updatingAll,
                                    onClick = {
                                        val newBill = monthlyBillText.toIntOrNull()
                                        if (newBill == null || newBill <= 0) {
                                            statusBanner = "সঠিক মাসিক মূল বিল লিখুন (যেমন 500 বা 1000)"
                                            return@Button
                                        }
                                        updatingAll = true
                                        store.setMonthlyBaseBill(router.id, newBill)
                                        scope.launch {
                                            var updatedCount = 0
                                            for (p in packages) {
                                                val days = (p.durationMinutes / 1440).coerceAtLeast(1)
                                                val newPrice = calcAutoPrice(newBill, days)
                                                val res = AdminApiClient.updatePackage(
                                                    router, p.id, p.name, p.durationMinutes,
                                                    p.speedDownKbps, p.speedUpKbps, p.dataLimitMb, newPrice
                                                )
                                                if (res.isSuccess) updatedCount++
                                            }
                                            pkgDays.toIntOrNull()?.let { d ->
                                                pkgPrice = calcAutoPrice(newBill, d).toString()
                                            }
                                            loadWorkspaceData()
                                            updatingAll = false
                                            statusBanner = "মাসিক বিল ৳$newBill অনুযায়ী ${updatedCount}টি প্যাকেজের দাম আপডেট হয়েছে!"
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(if (updatingAll) "আপডেট হচ্ছে..." else "সব প্যাকেজের দাম আপডেট করুন")
                                }
                            }
                        }
                    }

                    // Existing Packages List with Delete Button
                    item {
                        Text("বর্তমান সব প্যাকেজের তালিকা (${packages.size})", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                    if (packages.isEmpty()) {
                        item {
                            Text("কোনো প্যাকেজ নেই। নিচের ফর্ম থেকে নতুন প্যাকেজ যোগ করুন।", fontSize = 13.sp, color = Color(0xFF64748B))
                        }
                    }
                    items(packages, key = { it.id }) { p ->
                        val d = (p.durationMinutes / 1440).coerceAtLeast(1)
                        Card {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(p.name, fontWeight = FontWeight.Bold)
                                    Text("$d দিন (${p.durationMinutes} মি) • ${p.speedDownKbps / 1024} Mbps", fontSize = 12.sp, color = Color(0xFF64748B))
                                }
                                Text("৳${p.priceBdt}", fontWeight = FontWeight.ExtraBold, color = Color(0xFF0F766E), fontSize = 16.sp)
                                Spacer(Modifier.width(6.dp))
                                IconButton(onClick = { pkgToDelete = p }) {
                                    Icon(Icons.Default.Delete, contentDescription = "Delete Package", tint = Color(0xFFDC2626))
                                }
                            }
                        }
                    }

                    // Add New Package Form (below the list)
                    item {
                        Card {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("নতুন প্যাকেজ অ্যাড করুন", fontWeight = FontWeight.Bold)
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf(1, 3, 7, 15, 30).forEach { d ->
                                        val bill = monthlyBillText.toIntOrNull() ?: 500
                                        FilterChip(
                                            selected = pkgDays.toIntOrNull() == d,
                                            onClick = {
                                                pkgDays = d.toString()
                                                pkgName = "$d দিন প্যাক"
                                                pkgPrice = calcAutoPrice(bill, d).toString()
                                            },
                                            label = { Text("${d}দিন") }
                                        )
                                    }
                                }

                                OutlinedTextField(pkgName, { pkgName = it }, label = { Text("প্যাকেজের নাম") }, modifier = Modifier.fillMaxWidth())
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(
                                        value = pkgDays,
                                        onValueChange = { txt ->
                                            pkgDays = txt
                                            val d = txt.toIntOrNull()
                                            val bill = monthlyBillText.toIntOrNull()
                                            if (d != null && bill != null && d > 0) {
                                                pkgPrice = calcAutoPrice(bill, d).toString()
                                            }
                                        },
                                        label = { Text("মেয়াদ (দিন)") },
                                        singleLine = true,
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedTextField(pkgMbps, { pkgMbps = it }, label = { Text("স্পিড (Mbps)") }, singleLine = true, modifier = Modifier.weight(1f))
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedTextField(pkgDataMb, { pkgDataMb = it }, label = { Text("ডাটা MB (0=Unl)") }, singleLine = true, modifier = Modifier.weight(1f))
                                    OutlinedTextField(pkgPrice, { pkgPrice = it }, label = { Text("দাম (৳) [অটো]") }, singleLine = true, modifier = Modifier.weight(1f))
                                }
                                val daysVal = (pkgDays.toIntOrNull() ?: 1).coerceAtLeast(1)
                                Text(
                                    "হিসাব: $daysVal দিন = ${daysVal * 1440} মিনিট • সূত্র: round((${monthlyBillText.toIntOrNull() ?: 500} / 30) × $daysVal) = ৳${calcAutoPrice(monthlyBillText.toIntOrNull() ?: 500, daysVal)}",
                                    fontSize = 11.sp,
                                    color = Color(0xFF0F766E)
                                )
                                Button(
                                    onClick = {
                                        val down = (pkgMbps.toIntOrNull() ?: 5) * 1024
                                        val days = (pkgDays.toIntOrNull() ?: 1).coerceAtLeast(1)
                                        val durationMinutes = days * 1440
                                        val finalPrice = pkgPrice.toIntOrNull() ?: calcAutoPrice(monthlyBillText.toIntOrNull() ?: 500, days)
                                        scope.launch {
                                            AdminApiClient.addPackage(
                                                router, pkgName.ifBlank { "$days দিন প্যাক" }, durationMinutes,
                                                down, down / 2, pkgDataMb.toIntOrNull() ?: 0, finalPrice
                                            ).onSuccess {
                                                pkgName = ""
                                                statusBanner = "নতুন প্যাকেজ ($days দিন — ৳$finalPrice) যোগ হয়েছে"
                                                loadWorkspaceData()
                                            }.onFailure { statusBanner = it.message }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("প্যাকেজ যোগ করুন") }
                            }
                        }
                    }
                }

                pkgToDelete?.let { target ->
                    AlertDialog(
                        onDismissRequest = { pkgToDelete = null },
                        title = { Text("প্যাকেজ মুছবেন?") },
                        text = { Text("আপনি কি '${target.name}' (৳${target.priceBdt}) প্যাকেজটি মুছে ফেলতে চান?") },
                        confirmButton = {
                            TextButton(onClick = {
                                val del = target
                                pkgToDelete = null
                                scope.launch {
                                    AdminApiClient.deletePackage(router, del.id)
                                        .onSuccess {
                                            statusBanner = "'${del.name}' মুছে ফেলা হয়েছে"
                                            loadWorkspaceData()
                                        }
                                        .onFailure { statusBanner = it.message }
                                }
                            }) { Text("Delete", color = Color(0xFFDC2626)) }
                        },
                        dismissButton = {
                            TextButton(onClick = { pkgToDelete = null }) { Text("Cancel") }
                        }
                    )
                }
            }

            4 -> { // Automation 4: Network & Router Setup + LuCI Shortcut
                var wanMode by remember { mutableStateOf("dhcp") }
                var pppoeUser by remember { mutableStateOf("") }
                var pppoePass by remember { mutableStateOf("") }
                var wifiSsid by remember { mutableStateOf(router.name) }
                var hostname by remember { mutableStateOf("FR-Router") }

                LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        Card {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Network & Router Setup (PPPoE / DHCP / WiFi)", fontWeight = FontWeight.Bold)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(selected = wanMode == "dhcp", onClick = { wanMode = "dhcp" }, label = { Text("Dynamic IP (DHCP)") })
                                    FilterChip(selected = wanMode == "pppoe", onClick = { wanMode = "pppoe" }, label = { Text("PPPoE") })
                                }
                                if (wanMode == "pppoe") {
                                    OutlinedTextField(pppoeUser, { pppoeUser = it }, label = { Text("PPPoE Username") }, modifier = Modifier.fillMaxWidth())
                                    OutlinedTextField(pppoePass, { pppoePass = it }, label = { Text("PPPoE Password") }, modifier = Modifier.fillMaxWidth())
                                }
                                OutlinedTextField(wifiSsid, { wifiSsid = it }, label = { Text("Open WiFi SSID (পাসওয়ার্ড ছাড়া)") }, modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(hostname, { hostname = it }, label = { Text("Router Hostname") }, modifier = Modifier.fillMaxWidth())
                                Button(
                                    onClick = {
                                        scope.launch {
                                            AdminApiClient.applyNetwork(router, wanMode, pppoeUser, pppoePass, wifiSsid, hostname)
                                                .onSuccess { statusBanner = it }
                                                .onFailure { statusBanner = it.message }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("Save & Apply (15s Auto-Rollback Guard)") }

                                OutlinedButton(
                                    onClick = {
                                        val luciHost = runCatching { Uri.parse(router.baseUrl).host }.getOrNull() ?: "192.168.1.1"
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("http://$luciHost/")))
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Default.OpenInBrowser, contentDescription = null)
                                    Spacer(Modifier.width(6.dp))
                                    Text("Open OpenWrt LuCI")
                                }
                            }
                        }
                    }
                }
            }

            5 -> { // Unlimited Admins + Share Access QR + Backup & Clone
                var newAdminUser by remember { mutableStateOf("") }
                var newAdminPass by remember { mutableStateOf("") }
                var newAdminRole by remember { mutableStateOf("manager") }

                LazyColumn(contentPadding = PaddingValues(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    item {
                        Card {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Backup & 1-Click Config Clone (Automation 2)", fontWeight = FontWeight.Bold)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = {
                                            scope.launch {
                                                AdminApiClient.exportConfig(router)
                                                    .onSuccess { json ->
                                                        store.saveLastBackupJson(json)
                                                        statusBanner = "ব্যাকআপ সেভ হয়েছে (${json.length} bytes)"
                                                    }
                                                    .onFailure { statusBanner = it.message }
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) { Text("Backup Export") }

                                    OutlinedButton(
                                        onClick = {
                                            val saved = store.getLastBackupJson()
                                            if (saved == null) {
                                                statusBanner = "আগে অন্য রাউটার থেকে Backup Export করুন"
                                            } else {
                                                scope.launch {
                                                    AdminApiClient.importConfig(router, saved)
                                                        .onSuccess { statusBanner = it; loadWorkspaceData() }
                                                        .onFailure { statusBanner = it.message }
                                                }
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) { Text("Clone Here") }
                                }
                            }
                        }
                    }

                    item {
                        Card {
                            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("আনলিমিটেড অ্যাডমিন ও QR শেয়ারিং", fontWeight = FontWeight.Bold)
                                OutlinedTextField(newAdminUser, { newAdminUser = it }, label = { Text("নতুন অ্যাডমিন ইউজারনেম") }, modifier = Modifier.fillMaxWidth())
                                OutlinedTextField(newAdminPass, { newAdminPass = it }, label = { Text("পাসওয়ার্ড") }, modifier = Modifier.fillMaxWidth())
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilterChip(selected = newAdminRole == "manager", onClick = { newAdminRole = "manager" }, label = { Text("Manager") })
                                    FilterChip(selected = newAdminRole == "super_admin", onClick = { newAdminRole = "super_admin" }, label = { Text("Super Admin") })
                                }
                                Button(
                                    onClick = {
                                        scope.launch {
                                            AdminApiClient.createAdmin(router, newAdminUser, newAdminPass, newAdminRole)
                                                .onSuccess {
                                                    newAdminUser = ""
                                                    newAdminPass = ""
                                                    statusBanner = "নতুন অ্যাডমিন তৈরি হয়েছে: ${it.username}"
                                                    loadWorkspaceData()
                                                }
                                                .onFailure { statusBanner = it.message }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) { Text("নতুন অ্যাডমিন তৈরি করুন") }
                            }
                        }
                    }

                    items(admins, key = { it.id }) { adm ->
                        Card {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text("${adm.username} (${adm.role})", fontWeight = FontWeight.Bold)
                                    Text("Token: ${adm.apiToken.take(14)}...", fontSize = 11.sp, color = Color(0xFF64748B))
                                }
                                FilledTonalButton(onClick = {
                                    val payload = QrUtils.encodeAdminSharePayload(router, adm.apiToken, adm.username)
                                    qrTitle = "Share Access: ${adm.username}"
                                    qrBitmap = QrUtils.generateQrBitmap(payload)
                                }) {
                                    Icon(Icons.Default.QrCode2, contentDescription = null)
                                    Spacer(Modifier.width(4.dp))
                                    Text("Share QR")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    qrBitmap?.let { bmp ->
        AlertDialog(
            onDismissRequest = { qrBitmap = null },
            title = { Text(qrTitle) },
            text = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(bitmap = bmp.asImageBitmap(), contentDescription = "QR", modifier = Modifier.size(230.dp))
                    Spacer(Modifier.height(8.dp))
                    Text("অন্য যেকোনো অ্যাডমিন ফোন থেকে 'Scan Admin QR' দিয়ে এই রাউটার কন্ট্রোল করতে পারবে।", fontSize = 12.sp)
                }
            },
            confirmButton = { TextButton(onClick = { qrBitmap = null }) { Text("Close") } }
        )
    }
}
