package com.kuliah.app.ui

import android.app.DatePickerDialog
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kuliah.app.data.OrderDetailDto
import java.time.LocalDate

@Composable
fun RestoranApp(vm: RestoranViewModel = viewModel()) {
    val state by vm.uiState.collectAsState()

    Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
        if (state.session == null) {
            LoginScreen(
                state = state,
                onBaseUrlChange = vm::updateBaseUrlInput,
                onUsernameChange = vm::updateUsernameInput,
                onPasswordChange = vm::updatePasswordInput,
                onLogin = vm::login,
                modifier = Modifier.padding(innerPadding)
            )
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                HeaderBar(
                    username = state.session!!.username,
                    baseUrl = state.session!!.baseUrl,
                    onLogout = vm::logout
                )
                TabSelectorBar(
                    currentTab = state.currentTab,
                    cartCount = state.cartEntries.sumOf { it.jumlahPorsi },
                    onSelectTab = vm::selectTab
                )
                HorizontalDivider()

                Box(modifier = Modifier.fillMaxSize()) {
                    when (state.currentTab) {
                        AppTab.MENU -> MenuScreen(state = state, vm = vm)
                        AppTab.PESANAN_BARU -> PesananBaruScreen(state = state, vm = vm)
                        AppTab.RIWAYAT -> RiwayatAndDetailScreen(state = state, vm = vm)
                        AppTab.UPDATE_STATUS -> UpdateStatusScreen(state = state, vm = vm)
                        AppTab.STATISTIK -> StatistikHarianScreen(state = state, vm = vm)
                    }
                }
            }
        }
    }
}

@Composable
private fun LoginScreen(
    state: RestoranUiState,
    onBaseUrlChange: (String) -> Unit,
    onUsernameChange: (String) -> Unit,
    onPasswordChange: (String) -> Unit,
    onLogin: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = "Restoran — Pelayan",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Masukkan alamat API dan kredensial Basic Auth akun uji (hanya disimpan di memori).",
            style = MaterialTheme.typography.bodyMedium
        )
        Spacer(modifier = Modifier.height(16.dp))

        OutlinedTextField(
            value = state.baseUrlInput,
            onValueChange = onBaseUrlChange,
            label = { Text("Alamat Dasar API") },
            singleLine = true,
            enabled = !state.isLoggingIn,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(10.dp))

        OutlinedTextField(
            value = state.usernameInput,
            onValueChange = onUsernameChange,
            label = { Text("Username Basic Auth") },
            singleLine = true,
            enabled = !state.isLoggingIn,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(10.dp))

        OutlinedTextField(
            value = state.passwordInput,
            onValueChange = onPasswordChange,
            label = { Text("Kata Sandi") },
            singleLine = true,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
            enabled = !state.isLoggingIn,
            modifier = Modifier.fillMaxWidth()
        )

        if (state.loginError != null) {
            Spacer(modifier = Modifier.height(12.dp))
            ErrorBanner(message = state.loginError, onRetry = onLogin)
        }

        Spacer(modifier = Modifier.height(16.dp))
        Button(
            onClick = onLogin,
            enabled = !state.isLoggingIn,
            modifier = Modifier.fillMaxWidth()
        ) {
            if (state.isLoggingIn) {
                CircularProgressIndicator(modifier = Modifier.height(18.dp).width(18.dp), strokeWidth = 2.dp)
                Spacer(modifier = Modifier.width(8.dp))
            }
            Text(if (state.isLoggingIn) "Memverifikasi..." else "Masuk")
        }
    }
}

@Composable
private fun HeaderBar(
    username: String,
    baseUrl: String,
    onLogout: () -> Unit
) {
    Surface(tonalElevation = 2.dp, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Akun: $username",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = baseUrl,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1
                )
            }
            OutlinedButton(onClick = onLogout) {
                Text("Keluar")
            }
        }
    }
}

@Composable
private fun TabSelectorBar(
    currentTab: AppTab,
    cartCount: Int,
    onSelectTab: (AppTab) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        AppTab.entries.forEach { tab ->
            val label = if (tab == AppTab.PESANAN_BARU && cartCount > 0) {
                "${tab.title} ($cartCount)"
            } else {
                tab.title
            }
            FilterChip(
                selected = currentTab == tab,
                onClick = { onSelectTab(tab) },
                label = { Text(label) }
            )
        }
    }
}

@Composable
private fun MenuScreen(state: RestoranUiState, vm: RestoranViewModel) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Daftar Menu Aktif", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            OutlinedButton(onClick = vm::loadMenu, enabled = !state.isMenuLoading) {
                Text("Muat Ulang")
            }
        }
        Spacer(modifier = Modifier.height(8.dp))

        if (state.menuError != null) {
            val note = if (state.menuItems.isNotEmpty()) {
                "${state.menuError} (Menampilkan data menu terakhir.)"
            } else {
                state.menuError
            }
            ErrorBanner(message = note, onRetry = vm::loadMenu)
            Spacer(modifier = Modifier.height(8.dp))
        }

        if (state.isMenuLoading && state.menuItems.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (state.menuItems.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Daftar menu aktif kosong.")
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.menuItems, key = { it.kodeMakanan }) { item ->
                    val inCart = state.cartEntries
                        .firstOrNull { it.kodeMakanan == item.kodeMakanan }
                        ?.jumlahPorsi ?: 0
                    Card(modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "[${item.kodeMakanan}] ${item.namaMakanan}",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = RestoranLogic.formatRupiah(item.hargaRupiah),
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (inCart > 0) {
                                    OutlinedButton(onClick = { vm.addOrMergeCartItem(item, -1) }) {
                                        Text("-")
                                    }
                                    Text(
                                        text = " $inCart ",
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Button(onClick = { vm.addOrMergeCartItem(item, 1) }) {
                                    Text("+ Pesan")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PesananBaruScreen(state: RestoranUiState, vm: RestoranViewModel) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp)
    ) {
        Text("Buat Pesanan Baru", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(8.dp))

        OutlinedTextField(
            value = state.nomorMejaInput,
            onValueChange = vm::updateNomorMeja,
            label = { Text("Nomor Meja (1–999)") },
            singleLine = true,
            enabled = !state.isSubmittingOrder,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(10.dp))

        Text("Pilih / Tambah Porsi dari Menu:", style = MaterialTheme.typography.titleSmall)
        Spacer(modifier = Modifier.height(4.dp))
        if (state.menuItems.isEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Menu belum dimuat.", modifier = Modifier.weight(1f))
                OutlinedButton(onClick = vm::loadMenu) { Text("Muat Menu") }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                state.menuItems.forEach { item ->
                    OutlinedButton(
                        onClick = { vm.addOrMergeCartItem(item, 1) },
                        enabled = !state.isSubmittingOrder
                    ) {
                        Text("+ ${item.kodeMakanan} (${item.namaMakanan})")
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        Text("Rincian Item Pesanan:", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
        Spacer(modifier = Modifier.height(4.dp))

        if (state.cartEntries.isEmpty()) {
            Text("Belum ada makanan dipilih. Tambahkan dari tombol di atas atau dari tab Menu.")
        } else {
            state.cartEntries.forEach { entry ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("[${entry.kodeMakanan}] ${entry.namaMakanan}", fontWeight = FontWeight.SemiBold)
                            Text(
                                "${RestoranLogic.formatRupiah(entry.hargaRupiah)} x ${entry.jumlahPorsi} = " +
                                    RestoranLogic.formatRupiah(entry.hargaRupiah.toLong() * entry.jumlahPorsi)
                            )
                        }
                        OutlinedTextField(
                            value = entry.jumlahPorsi.toString(),
                            onValueChange = { vm.setCartItemPortion(entry.kodeMakanan, it) },
                            label = { Text("Porsi") },
                            singleLine = true,
                            enabled = !state.isSubmittingOrder,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.width(92.dp)
                        )
                    }
                }
            }
            val estimasiTotal = state.cartEntries.sumOf { it.hargaRupiah.toLong() * it.jumlahPorsi }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Estimasi Total: ${RestoranLogic.formatRupiah(estimasiTotal)}",
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Idempotency-Key aktif: ${state.draftIdempotencyKey}",
            style = MaterialTheme.typography.bodySmall
        )

        if (state.orderFormError != null) {
            Spacer(modifier = Modifier.height(8.dp))
            ErrorBanner(message = state.orderFormError, onRetry = vm::submitNewOrder)
        }

        Spacer(modifier = Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = vm::submitNewOrder,
                enabled = !state.isSubmittingOrder,
                modifier = Modifier.weight(1f)
            ) {
                Text(if (state.isSubmittingOrder) "Mengirim..." else "Kirim Pesanan")
            }
            OutlinedButton(
                onClick = vm::startFreshOrderDraft,
                enabled = !state.isSubmittingOrder
            ) {
                Text("Reset Baru")
            }
        }

        state.lastSubmittedOrder?.let { submitted ->
            Spacer(modifier = Modifier.height(16.dp))
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp)) {
                    Text(
                        text = "Respons Server (HTTP ${submitted.httpStatus})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text("ID Pesanan: ${submitted.detail.id}")
                    Text("Status: ${submitted.detail.status}")
                    Text("Total: ${RestoranLogic.formatRupiah(submitted.detail.totalRupiah)}")
                    Text(
                        text = "Kunci: ${submitted.idempotencyKey}",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = vm::replayLastOrderPost,
                        enabled = !state.isSubmittingOrder,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Ulangi POST Kunci Sama (Uji Idempotensi 200)")
                    }
                }
            }
        }
    }
}

@Composable
private fun RiwayatAndDetailScreen(state: RestoranUiState, vm: RestoranViewModel) {
    if (state.selectedOrderDetail != null || state.isDetailLoading || state.detailError != null) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(12.dp)
        ) {
            OutlinedButton(onClick = vm::closeOrderDetail) {
                Text("← Kembali ke Riwayat")
            }
            Spacer(modifier = Modifier.height(8.dp))

            if (state.isDetailLoading) {
                CircularProgressIndicator()
            }
            if (state.detailError != null) {
                ErrorBanner(message = state.detailError, onRetry = null)
                Spacer(modifier = Modifier.height(8.dp))
            }
            state.selectedOrderDetail?.let { detail ->
                OrderDetailCard(
                    detail = detail,
                    isUpdating = state.isDetailUpdatingStatus,
                    onChangeStatus = { target -> vm.updateDetailOrderStatus(detail.id, target) }
                )
            }
        }
        return
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Riwayat Pesanan Terbaru", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            OutlinedButton(onClick = { vm.loadHistory(reset = true) }, enabled = !state.isHistoryLoading) {
                Text("Muat Ulang")
            }
        }
        Spacer(modifier = Modifier.height(8.dp))

        if (state.historyError != null) {
            val msg = if (state.historyOrders.isNotEmpty()) {
                "${state.historyError} (Menampilkan data riwayat terakhir.)"
            } else {
                state.historyError
            }
            ErrorBanner(message = msg, onRetry = { vm.loadHistory(reset = true) })
            Spacer(modifier = Modifier.height(8.dp))
        }

        if (state.isHistoryLoading && state.historyOrders.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (state.historyOrders.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Belum ada riwayat pesanan.")
            }
        } else {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(state.historyOrders, key = { it.id }) { order ->
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { vm.openOrderDetail(order.id) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Pesanan #${order.id} — Meja ${order.nomorMeja}",
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = RestoranLogic.formatTimestampWib(order.dibuatPada),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            Text(
                                text = order.status.uppercase(),
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
                if (state.sebelumBerikutnya != null) {
                    item(key = "load_more") {
                        Button(
                            onClick = { vm.loadHistory(reset = false) },
                            enabled = !state.isHistoryLoadingMore,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                if (state.isHistoryLoadingMore) {
                                    "Memuat..."
                                } else {
                                    "Muat Halaman Berikutnya"
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun UpdateStatusScreen(state: RestoranUiState, vm: RestoranViewModel) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp)
    ) {
        Text("Update Status Pesanan (ID)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = state.lookupOrderIdInput,
                onValueChange = vm::updateLookupOrderIdInput,
                label = { Text("ID Pesanan") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = vm::lookupOrderById,
                enabled = !state.isLookupLoading
            ) {
                Text(if (state.isLookupLoading) "Mencari..." else "Cari")
            }
        }

        if (state.lookupError != null) {
            Spacer(modifier = Modifier.height(8.dp))
            ErrorBanner(message = state.lookupError, onRetry = vm::lookupOrderById)
        }
        if (state.lookupMessage != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Card(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = state.lookupMessage,
                    modifier = Modifier.padding(10.dp),
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        state.lookupOrderDetail?.let { detail ->
            Spacer(modifier = Modifier.height(12.dp))
            OrderDetailCard(
                detail = detail,
                isUpdating = state.isLookupUpdating,
                onChangeStatus = vm::changeLookupOrderStatus
            )
        }
    }
}

@Composable
private fun OrderDetailCard(
    detail: OrderDetailDto,
    isUpdating: Boolean,
    onChangeStatus: (String) -> Unit
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(
                text = "Pesanan #${detail.id} (Meja ${detail.nomorMeja})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text("Status Saat Ini: ${detail.status}")
            Text("Waktu Dibuat: ${RestoranLogic.formatTimestampWib(detail.dibuatPada)}")
            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider()
            Spacer(modifier = Modifier.height(8.dp))

            Text("Daftar Item:", fontWeight = FontWeight.SemiBold)
            detail.items.forEach { item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "[${item.kodeMakanan}] ${item.namaMakanan} (${item.jumlahPorsi} x ${RestoranLogic.formatRupiah(item.hargaSatuanRupiah)})",
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = RestoranLogic.formatRupiah(item.subtotalRupiah),
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider()
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "Total: ${RestoranLogic.formatRupiah(detail.totalRupiah)}",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )

            Spacer(modifier = Modifier.height(12.dp))
            val allowed = RestoranLogic.allowedNextStatuses(detail.status)
            if (allowed.isEmpty()) {
                Text(
                    text = "Status akhir (${detail.status}) — tidak ada tindakan perubahan status lanjutan.",
                    style = MaterialTheme.typography.bodySmall
                )
            } else {
                Text("Ubah Status:", fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    allowed.forEach { nextStatus ->
                        Button(
                            onClick = { onChangeStatus(nextStatus) },
                            enabled = !isUpdating
                        ) {
                            Text("→ $nextStatus")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatistikHarianScreen(state: RestoranUiState, vm: RestoranViewModel) {
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(12.dp)
    ) {
        Text("Statistik Harian (Zona WIB)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = "Mengelompokkan pesanan berdasarkan waktu pembuatan (Asia/Jakarta).",
            style = MaterialTheme.typography.bodySmall
        )
        Spacer(modifier = Modifier.height(12.dp))

        Card(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp)) {
                Text("Tanggal Terpilih: ${state.selectedStatsDate}", fontWeight = FontWeight.SemiBold)
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            val d = state.selectedStatsDate
                            DatePickerDialog(
                                context,
                                { _, year, monthZeroBased, dayOfMonth ->
                                    vm.updateStatsDate(LocalDate.of(year, monthZeroBased + 1, dayOfMonth))
                                },
                                d.year,
                                d.monthValue - 1,
                                d.dayOfMonth
                            ).show()
                        },
                        enabled = !state.isStatsLoading
                    ) {
                        Text("Pilih Tanggal")
                    }
                    Button(
                        onClick = vm::loadDailyStats,
                        enabled = !state.isStatsLoading
                    ) {
                        Text(if (state.isStatsLoading) "Memuat..." else "Tampilkan")
                    }
                }
            }
        }

        if (state.isStatsLoading) {
            Spacer(modifier = Modifier.height(16.dp))
            CircularProgressIndicator()
        }

        if (state.statsError != null) {
            Spacer(modifier = Modifier.height(12.dp))
            ErrorBanner(message = state.statsError, onRetry = vm::loadDailyStats)
        }

        state.statsResult?.let { stats ->
            Spacer(modifier = Modifier.height(14.dp))
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = "Hasil Tanggal ${stats.tanggal} (WIB)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text("Jumlah Pesanan Total: ${stats.totalPesanan}", fontWeight = FontWeight.SemiBold)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("• Baru: ${stats.baru}")
                    Text("• Diproses: ${stats.diproses}")
                    Text("• Selesai: ${stats.selesai}")
                    Text("• Dibatalkan: ${stats.dibatalkan}")
                    Spacer(modifier = Modifier.height(8.dp))
                    HorizontalDivider()
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Nilai Pesanan Selesai: ${RestoranLogic.formatRupiah(stats.nilaiSelesaiRupiah)}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun ErrorBanner(
    message: String,
    onRetry: (() -> Unit)?
) {
    Surface(
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        shape = MaterialTheme.shapes.small,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f)
            )
            if (onRetry != null) {
                TextButton(onClick = onRetry) {
                    Text("Coba Lagi")
                }
            }
        }
    }
}
