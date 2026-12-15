package com.kuliah.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kuliah.app.data.ApiConfig
import com.kuliah.app.data.AuthSession
import com.kuliah.app.data.CreateOrderItemRequest
import com.kuliah.app.data.CreateOrderRequest
import com.kuliah.app.data.ErrorMapper
import com.kuliah.app.data.MenuItemDto
import com.kuliah.app.data.OrderDetailDto
import com.kuliah.app.data.OrderSummaryDto
import com.kuliah.app.data.RestoranApi
import com.kuliah.app.data.UpdateStatusRequest
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.LinkedHashMap
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AppTab(val title: String) {
    MENU("Menu"),
    PESANAN_BARU("Pesanan Baru"),
    RIWAYAT("Riwayat"),
    UPDATE_STATUS("Update Status"),
    STATISTIK("Statistik")
}

data class DraftCartEntry(
    val kodeMakanan: String,
    val namaMakanan: String,
    val hargaRupiah: Int,
    val jumlahPorsi: Int
)

data class SubmittedOrderInfo(
    val httpStatus: Int,
    val detail: OrderDetailDto,
    val idempotencyKey: String,
    val requestBody: CreateOrderRequest
)

data class DailyStatsResult(
    val tanggal: LocalDate,
    val totalPesanan: Int,
    val baru: Int,
    val diproses: Int,
    val selesai: Int,
    val dibatalkan: Int,
    val nilaiSelesaiRupiah: Long
)

object RestoranLogic {
    val WIB: ZoneId = ZoneId.of("Asia/Jakarta")
    private val WIB_DISPLAY_FMT: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss 'WIB'")
    private val ID_REGEX = Regex("^[1-9][0-9]{0,19}$")

    fun formatRupiah(amount: Number): String {
        val nf = NumberFormat.getIntegerInstance(Locale.forLanguageTag("id-ID"))
        return "Rp" + nf.format(amount.toLong())
    }

    fun formatTimestampWib(isoUtc: String): String {
        return runCatching {
            WIB_DISPLAY_FMT.format(Instant.parse(isoUtc).atZone(WIB))
        }.getOrDefault(isoUtc)
    }

    fun extractWibDate(isoUtc: String): LocalDate? {
        return runCatching {
            Instant.parse(isoUtc).atZone(WIB).toLocalDate()
        }.getOrNull()
    }

    fun isValidOrderId(raw: String): Boolean {
        val trimmed = raw.trim()
        if (!ID_REGEX.matches(trimmed)) return false
        return runCatching { java.lang.Long.parseUnsignedLong(trimmed) }.isSuccess
    }

    fun allowedNextStatuses(currentStatus: String): List<String> = when (currentStatus) {
        "baru" -> listOf("diproses", "dibatalkan")
        "diproses" -> listOf("selesai")
        else -> emptyList()
    }

    /**
     * Menggabungkan porsi untuk kode_makanan yang sama terlebih dahulu,
     * lalu memvalidasi nomor meja (1..999), jumlah jenis makanan (1..50),
     * dan total porsi per makanan (1..999) sesuai Panduan Bagian 4.
     */
    fun mergeAndValidateOrder(
        nomorMejaRaw: String,
        rawItems: List<Pair<String, Int>>
    ): Result<CreateOrderRequest> {
        val meja = nomorMejaRaw.trim().toIntOrNull()
        if (meja == null || meja !in 1..999) {
            return Result.failure(IllegalArgumentException("Nomor meja harus bilangan bulat 1–999."))
        }
        if (rawItems.isEmpty()) {
            return Result.failure(IllegalArgumentException("Pilih minimal 1 makanan dari menu."))
        }

        val merged = LinkedHashMap<String, Int>()
        for ((kodeRaw, porsi) in rawItems) {
            val kode = kodeRaw.trim()
            if (kode.isEmpty()) {
                return Result.failure(IllegalArgumentException("Kode makanan tidak boleh kosong."))
            }
            if (porsi !in 1..999) {
                return Result.failure(IllegalArgumentException("Jumlah porsi untuk $kode harus 1–999."))
            }
            merged[kode] = (merged[kode] ?: 0) + porsi
        }

        if (merged.size !in 1..50) {
            return Result.failure(IllegalArgumentException("Pesanan harus memuat 1–50 jenis makanan."))
        }
        for ((kode, totalPorsi) in merged) {
            if (totalPorsi !in 1..999) {
                return Result.failure(
                    IllegalArgumentException("Total porsi gabungan untuk $kode ($totalPorsi) harus 1–999.")
                )
            }
        }

        val items = merged.entries.map { (kode, total) ->
            CreateOrderItemRequest(kodeMakanan = kode, jumlahPorsi = total)
        }
        return Result.success(CreateOrderRequest(nomorMeja = meja, items = items))
    }

    /**
     * Menghitung statistik harian untuk tanggal (zona Asia/Jakarta).
     * Setiap ID pesanan dihitung tepat satu kali.
     */
    fun aggregateDailyStats(
        targetDate: LocalDate,
        allOrders: List<OrderSummaryDto>,
        completedTotalsById: Map<String, Int>
    ): DailyStatsResult {
        val uniqueById = LinkedHashMap<String, OrderSummaryDto>()
        for (order in allOrders) {
            if (!uniqueById.containsKey(order.id)) {
                uniqueById[order.id] = order
            }
        }

        var baru = 0
        var diproses = 0
        var selesai = 0
        var dibatalkan = 0
        var nilaiSelesai = 0L

        for (order in uniqueById.values) {
            val orderDate = extractWibDate(order.dibuatPada) ?: continue
            if (orderDate != targetDate) continue
            when (order.status) {
                "baru" -> baru++
                "diproses" -> diproses++
                "selesai" -> {
                    selesai++
                    nilaiSelesai += (completedTotalsById[order.id] ?: 0).toLong()
                }
                "dibatalkan" -> dibatalkan++
            }
        }

        val total = baru + diproses + selesai + dibatalkan
        return DailyStatsResult(
            tanggal = targetDate,
            totalPesanan = total,
            baru = baru,
            diproses = diproses,
            selesai = selesai,
            dibatalkan = dibatalkan,
            nilaiSelesaiRupiah = nilaiSelesai
        )
    }
}

data class RestoranUiState(
    // Auth & Session
    val baseUrlInput: String = ApiConfig.DEFAULT_BASE_URL,
    val usernameInput: String = "",
    val passwordInput: String = "",
    val session: AuthSession? = null,
    val isLoggingIn: Boolean = false,
    val loginError: String? = null,
    val currentTab: AppTab = AppTab.MENU,

    // Tab 1: Menu
    val menuItems: List<MenuItemDto> = emptyList(),
    val isMenuLoading: Boolean = false,
    val menuError: String? = null,

    // Tab 2: Pesanan Baru
    val nomorMejaInput: String = "",
    val cartEntries: List<DraftCartEntry> = emptyList(),
    val draftIdempotencyKey: String = UUID.randomUUID().toString(),
    val isSubmittingOrder: Boolean = false,
    val orderFormError: String? = null,
    val lastSubmittedOrder: SubmittedOrderInfo? = null,

    // Tab 3: Riwayat & Detail
    val historyOrders: List<OrderSummaryDto> = emptyList(),
    val sebelumBerikutnya: String? = null,
    val isHistoryLoading: Boolean = false,
    val isHistoryLoadingMore: Boolean = false,
    val historyError: String? = null,
    val selectedOrderDetail: OrderDetailDto? = null,
    val isDetailLoading: Boolean = false,
    val detailError: String? = null,
    val isDetailUpdatingStatus: Boolean = false,

    // Tab 4: Update Status berdasarkan ID
    val lookupOrderIdInput: String = "",
    val lookupOrderDetail: OrderDetailDto? = null,
    val isLookupLoading: Boolean = false,
    val isLookupUpdating: Boolean = false,
    val lookupMessage: String? = null,
    val lookupError: String? = null,

    // Tab 5: Statistik Harian
    val selectedStatsDate: LocalDate = LocalDate.now(RestoranLogic.WIB),
    val isStatsLoading: Boolean = false,
    val statsError: String? = null,
    val statsResult: DailyStatsResult? = null
)

class RestoranViewModel : ViewModel() {

    private val _uiState = MutableStateFlow(RestoranUiState())
    val uiState: StateFlow<RestoranUiState> = _uiState.asStateFlow()

    private var api: RestoranApi? = null

    fun updateBaseUrlInput(value: String) {
        _uiState.update { it.copy(baseUrlInput = value, loginError = null) }
    }

    fun updateUsernameInput(value: String) {
        _uiState.update { it.copy(usernameInput = value, loginError = null) }
    }

    fun updatePasswordInput(value: String) {
        _uiState.update { it.copy(passwordInput = value, loginError = null) }
    }

    fun login() {
        val state = _uiState.value
        if (state.isLoggingIn) return

        val normalizedUrl = ApiConfig.normalizeBaseUrl(state.baseUrlInput)
        if (normalizedUrl == null) {
            _uiState.update { it.copy(loginError = "Masukkan alamat API yang valid (diawali https:// atau http://).") }
            return
        }
        val username = state.usernameInput.trim()
        val password = state.passwordInput
        if (username.isEmpty() || password.isEmpty()) {
            _uiState.update { it.copy(loginError = "Masukkan username dan kata sandi akun uji.") }
            return
        }

        val candidateSession = AuthSession(baseUrl = normalizedUrl, username = username, password = password)
        val candidateApi = RestoranApi.create(candidateSession)

        _uiState.update { it.copy(isLoggingIn = true, loginError = null) }
        viewModelScope.launch {
            try {
                val response = candidateApi.getMenu()
                if (response.isSuccessful) {
                    val items = response.body()?.data.orEmpty()
                    api = candidateApi
                    _uiState.update {
                        it.copy(
                            session = candidateSession,
                            baseUrlInput = normalizedUrl,
                            passwordInput = "",
                            isLoggingIn = false,
                            loginError = null,
                            currentTab = AppTab.MENU,
                            menuItems = items,
                            menuError = null
                        )
                    }
                } else {
                    val err = ErrorMapper.fromResponse(response, "GET menu.php")
                    _uiState.update { it.copy(isLoggingIn = false, loginError = err) }
                }
            } catch (t: Throwable) {
                val err = ErrorMapper.fromThrowable(t)
                _uiState.update { it.copy(isLoggingIn = false, loginError = err) }
            }
        }
    }

    fun logout() {
        api = null
        val preservedUrl = _uiState.value.baseUrlInput
        _uiState.value = RestoranUiState(baseUrlInput = preservedUrl)
    }

    fun selectTab(tab: AppTab) {
        _uiState.update { it.copy(currentTab = tab) }
        if (tab == AppTab.MENU && _uiState.value.menuItems.isEmpty() && !_uiState.value.isMenuLoading) {
            loadMenu()
        } else if (tab == AppTab.RIWAYAT && _uiState.value.historyOrders.isEmpty() && !_uiState.value.isHistoryLoading) {
            loadHistory(reset = true)
        }
    }

    // ---- Tab 1: Menu ----

    fun loadMenu() {
        val currentApi = api ?: return
        if (_uiState.value.isMenuLoading) return

        _uiState.update { it.copy(isMenuLoading = true, menuError = null) }
        viewModelScope.launch {
            try {
                val response = currentApi.getMenu()
                if (response.isSuccessful) {
                    val items = response.body()?.data.orEmpty()
                    _uiState.update { it.copy(menuItems = items, isMenuLoading = false, menuError = null) }
                } else {
                    val err = ErrorMapper.fromResponse(response, "GET menu.php")
                    _uiState.update { it.copy(isMenuLoading = false, menuError = err) }
                }
            } catch (t: Throwable) {
                val err = ErrorMapper.fromThrowable(t)
                _uiState.update { it.copy(isMenuLoading = false, menuError = err) }
            }
        }
    }

    // ---- Tab 2: Pesanan Baru ----

    fun updateNomorMeja(value: String) {
        _uiState.update {
            it.copy(
                nomorMejaInput = value,
                draftIdempotencyKey = UUID.randomUUID().toString(),
                orderFormError = null
            )
        }
    }

    fun addOrMergeCartItem(menuItem: MenuItemDto, deltaPorsi: Int) {
        if (deltaPorsi == 0) return
        _uiState.update { state ->
            val mutable = state.cartEntries.toMutableList()
            val index = mutable.indexOfFirst { it.kodeMakanan == menuItem.kodeMakanan }
            if (index >= 0) {
                val updatedQty = mutable[index].jumlahPorsi + deltaPorsi
                if (updatedQty <= 0) {
                    mutable.removeAt(index)
                } else {
                    mutable[index] = mutable[index].copy(jumlahPorsi = updatedQty)
                }
            } else if (deltaPorsi > 0) {
                mutable.add(
                    DraftCartEntry(
                        kodeMakanan = menuItem.kodeMakanan,
                        namaMakanan = menuItem.namaMakanan,
                        hargaRupiah = menuItem.hargaRupiah,
                        jumlahPorsi = deltaPorsi
                    )
                )
            }
            state.copy(
                cartEntries = mutable,
                draftIdempotencyKey = UUID.randomUUID().toString(),
                orderFormError = null
            )
        }
    }

    fun setCartItemPortion(kodeMakanan: String, porsiText: String) {
        val parsed = porsiText.trim().toIntOrNull()
        _uiState.update { state ->
            val updated = if (parsed == null || parsed <= 0) {
                state.cartEntries.filterNot { it.kodeMakanan == kodeMakanan }
            } else {
                state.cartEntries.map {
                    if (it.kodeMakanan == kodeMakanan) it.copy(jumlahPorsi = parsed) else it
                }
            }
            state.copy(
                cartEntries = updated,
                draftIdempotencyKey = UUID.randomUUID().toString(),
                orderFormError = null
            )
        }
    }

    fun startFreshOrderDraft() {
        _uiState.update {
            it.copy(
                nomorMejaInput = "",
                cartEntries = emptyList(),
                draftIdempotencyKey = UUID.randomUUID().toString(),
                orderFormError = null,
                lastSubmittedOrder = null
            )
        }
    }

    fun submitNewOrder() {
        val currentApi = api ?: return
        val state = _uiState.value
        if (state.isSubmittingOrder) return

        val rawPairs = state.cartEntries.map { it.kodeMakanan to it.jumlahPorsi }
        val validated = RestoranLogic.mergeAndValidateOrder(state.nomorMejaInput, rawPairs)
        val requestBody = validated.getOrElse { err ->
            _uiState.update { it.copy(orderFormError = err.message) }
            return
        }

        val idempotencyKey = state.draftIdempotencyKey
        executePostOrder(currentApi, idempotencyKey, requestBody, clearCartOnSuccess = true)
    }

    /**
     * Mengirim ulang POST dengan Idempotency-Key dan body yang persis sama
     * untuk mendemonstrasikan respons HTTP 200 dengan ID pesanan yang sama (Panduan Bagian 8).
     */
    fun replayLastOrderPost() {
        val currentApi = api ?: return
        val state = _uiState.value
        if (state.isSubmittingOrder) return
        val last = state.lastSubmittedOrder ?: return

        executePostOrder(currentApi, last.idempotencyKey, last.requestBody, clearCartOnSuccess = false)
    }

    private fun executePostOrder(
        currentApi: RestoranApi,
        idempotencyKey: String,
        requestBody: CreateOrderRequest,
        clearCartOnSuccess: Boolean
    ) {
        _uiState.update { it.copy(isSubmittingOrder = true, orderFormError = null) }
        viewModelScope.launch {
            try {
                val response = currentApi.createOrder(idempotencyKey, requestBody)
                if (response.isSuccessful) {
                    val detail = response.body()?.data
                    if (detail != null) {
                        _uiState.update { prev ->
                            prev.copy(
                                isSubmittingOrder = false,
                                orderFormError = null,
                                nomorMejaInput = if (clearCartOnSuccess) "" else prev.nomorMejaInput,
                                cartEntries = if (clearCartOnSuccess) emptyList() else prev.cartEntries,
                                draftIdempotencyKey = if (clearCartOnSuccess) {
                                    UUID.randomUUID().toString()
                                } else {
                                    prev.draftIdempotencyKey
                                },
                                lastSubmittedOrder = SubmittedOrderInfo(
                                    httpStatus = response.code(),
                                    detail = detail,
                                    idempotencyKey = idempotencyKey,
                                    requestBody = requestBody
                                )
                            )
                        }
                    } else {
                        _uiState.update {
                            it.copy(isSubmittingOrder = false, orderFormError = "Respons pesanan kosong dari server.")
                        }
                    }
                } else {
                    val err = ErrorMapper.fromResponse(response, "POST pesanan.php")
                    _uiState.update { it.copy(isSubmittingOrder = false, orderFormError = err) }
                }
            } catch (t: Throwable) {
                // Jika koneksi terputus, draftIdempotencyKey dan isi keranjang dipertahankan agar coba lagi aman
                val err = ErrorMapper.fromThrowable(t)
                _uiState.update { it.copy(isSubmittingOrder = false, orderFormError = err) }
            }
        }
    }

    // ---- Tab 3: Riwayat & Detail ----

    fun loadHistory(reset: Boolean) {
        val currentApi = api ?: return
        val state = _uiState.value
        if (reset) {
            if (state.isHistoryLoading) return
            _uiState.update { it.copy(isHistoryLoading = true, historyError = null) }
        } else {
            val cursor = state.sebelumBerikutnya ?: return
            if (state.isHistoryLoading || state.isHistoryLoadingMore) return
            _uiState.update { it.copy(isHistoryLoadingMore = true, historyError = null) }
            fetchHistoryPage(currentApi, cursor, append = true)
            return
        }
        fetchHistoryPage(currentApi, sebelum = null, append = false)
    }

    private fun fetchHistoryPage(currentApi: RestoranApi, sebelum: String?, append: Boolean) {
        viewModelScope.launch {
            try {
                val response = currentApi.getOrders(sebelum = sebelum)
                if (response.isSuccessful) {
                    val body = response.body()
                    val incoming = body?.data.orEmpty()
                    val nextCursor = body?.sebelumBerikutnya
                    _uiState.update { prev ->
                        val combined = if (append) {
                            (prev.historyOrders + incoming).distinctBy { it.id }
                        } else {
                            incoming.distinctBy { it.id }
                        }
                        prev.copy(
                            historyOrders = combined,
                            sebelumBerikutnya = nextCursor,
                            isHistoryLoading = false,
                            isHistoryLoadingMore = false,
                            historyError = null
                        )
                    }
                } else {
                    val err = ErrorMapper.fromResponse(response, "GET pesanan.php")
                    _uiState.update {
                        it.copy(isHistoryLoading = false, isHistoryLoadingMore = false, historyError = err)
                    }
                }
            } catch (t: Throwable) {
                val err = ErrorMapper.fromThrowable(t)
                _uiState.update {
                    it.copy(isHistoryLoading = false, isHistoryLoadingMore = false, historyError = err)
                }
            }
        }
    }

    fun openOrderDetail(orderId: String) {
        val currentApi = api ?: return
        _uiState.update {
            it.copy(selectedOrderDetail = null, isDetailLoading = true, detailError = null)
        }
        viewModelScope.launch {
            try {
                val response = currentApi.getOrderDetail(orderId)
                if (response.isSuccessful) {
                    _uiState.update {
                        it.copy(
                            selectedOrderDetail = response.body()?.data,
                            isDetailLoading = false,
                            detailError = null
                        )
                    }
                } else {
                    val err = ErrorMapper.fromResponse(response, "GET pesanan.php?id=$orderId")
                    _uiState.update { it.copy(isDetailLoading = false, detailError = err) }
                }
            } catch (t: Throwable) {
                val err = ErrorMapper.fromThrowable(t)
                _uiState.update { it.copy(isDetailLoading = false, detailError = err) }
            }
        }
    }

    fun closeOrderDetail() {
        _uiState.update {
            it.copy(selectedOrderDetail = null, isDetailLoading = false, detailError = null)
        }
    }

    fun updateDetailOrderStatus(orderId: String, targetStatus: String) {
        val currentApi = api ?: return
        if (_uiState.value.isDetailUpdatingStatus) return

        _uiState.update { it.copy(isDetailUpdatingStatus = true, detailError = null) }
        viewModelScope.launch {
            try {
                val response = currentApi.updateOrderStatus(orderId, UpdateStatusRequest(targetStatus))
                if (response.isSuccessful) {
                    val updated = response.body()?.data
                    _uiState.update { prev ->
                        prev.copy(
                            isDetailUpdatingStatus = false,
                            selectedOrderDetail = updated ?: prev.selectedOrderDetail,
                            historyOrders = if (updated != null) {
                                prev.historyOrders.map { row ->
                                    if (row.id == updated.id) row.copy(status = updated.status) else row
                                }
                            } else {
                                prev.historyOrders
                            }
                        )
                    }
                } else {
                    val err = ErrorMapper.fromResponse(response, "PATCH pesanan.php?id=$orderId")
                    _uiState.update { it.copy(isDetailUpdatingStatus = false, detailError = err) }
                }
            } catch (t: Throwable) {
                val err = ErrorMapper.fromThrowable(t)
                _uiState.update { it.copy(isDetailUpdatingStatus = false, detailError = err) }
            }
        }
    }

    // ---- Tab 4: Update Status Pesanan berdasarkan ID ----

    fun updateLookupOrderIdInput(value: String) {
        _uiState.update { it.copy(lookupOrderIdInput = value, lookupError = null, lookupMessage = null) }
    }

    fun lookupOrderById() {
        val currentApi = api ?: return
        val state = _uiState.value
        if (state.isLookupLoading) return

        val trimmedId = state.lookupOrderIdInput.trim()
        if (!RestoranLogic.isValidOrderId(trimmedId)) {
            _uiState.update {
                it.copy(lookupError = "Masukkan ID pesanan berupa bilangan bulat positif yang valid.")
            }
            return
        }

        _uiState.update {
            it.copy(isLookupLoading = true, lookupError = null, lookupMessage = null)
        }
        viewModelScope.launch {
            try {
                val response = currentApi.getOrderDetail(trimmedId)
                if (response.isSuccessful) {
                    _uiState.update {
                        it.copy(
                            isLookupLoading = false,
                            lookupOrderDetail = response.body()?.data,
                            lookupError = null
                        )
                    }
                } else {
                    val err = ErrorMapper.fromResponse(response, "GET pesanan.php?id=$trimmedId")
                    _uiState.update {
                        it.copy(isLookupLoading = false, lookupOrderDetail = null, lookupError = err)
                    }
                }
            } catch (t: Throwable) {
                val err = ErrorMapper.fromThrowable(t)
                _uiState.update { it.copy(isLookupLoading = false, lookupError = err) }
            }
        }
    }

    fun changeLookupOrderStatus(targetStatus: String) {
        val currentApi = api ?: return
        val state = _uiState.value
        val detail = state.lookupOrderDetail ?: return
        if (state.isLookupUpdating) return

        _uiState.update { it.copy(isLookupUpdating = true, lookupError = null, lookupMessage = null) }
        viewModelScope.launch {
            try {
                val response = currentApi.updateOrderStatus(detail.id, UpdateStatusRequest(targetStatus))
                if (response.isSuccessful) {
                    val updated = response.body()?.data
                    _uiState.update { prev ->
                        prev.copy(
                            isLookupUpdating = false,
                            lookupOrderDetail = updated ?: prev.lookupOrderDetail,
                            lookupMessage = "Status pesanan #${detail.id} diperbarui menjadi '${updated?.status ?: targetStatus}'.",
                            historyOrders = if (updated != null) {
                                prev.historyOrders.map { row ->
                                    if (row.id == updated.id) row.copy(status = updated.status) else row
                                }
                            } else {
                                prev.historyOrders
                            }
                        )
                    }
                } else {
                    val err = ErrorMapper.fromResponse(response, "PATCH pesanan.php?id=${detail.id}")
                    _uiState.update { it.copy(isLookupUpdating = false, lookupError = err) }
                }
            } catch (t: Throwable) {
                val err = ErrorMapper.fromThrowable(t)
                _uiState.update { it.copy(isLookupUpdating = false, lookupError = err) }
            }
        }
    }

    // ---- Tab 5: Statistik Harian ----

    fun updateStatsDate(date: LocalDate) {
        _uiState.update { it.copy(selectedStatsDate = date, statsError = null) }
    }

    fun loadDailyStats() {
        val currentApi = api ?: return
        val state = _uiState.value
        if (state.isStatsLoading) return
        val targetDate = state.selectedStatsDate

        _uiState.update { it.copy(isStatsLoading = true, statsError = null, statsResult = null) }
        viewModelScope.launch {
            try {
                val allOrders = ArrayList<OrderSummaryDto>()
                val seenCursors = HashSet<String>()
                var cursor: String? = null

                while (true) {
                    val pageResp = currentApi.getOrders(sebelum = cursor)
                    if (!pageResp.isSuccessful) {
                        val err = ErrorMapper.fromResponse(pageResp, "GET pesanan.php")
                        _uiState.update {
                            it.copy(isStatsLoading = false, statsError = err, statsResult = null)
                        }
                        return@launch
                    }
                    val body = pageResp.body()
                    allOrders.addAll(body?.data.orEmpty())
                    val nextCursor = body?.sebelumBerikutnya
                    if (nextCursor.isNullOrBlank() || !seenCursors.add(nextCursor)) {
                        break
                    }
                    cursor = nextCursor
                }

                // Ambil detail hanya untuk pesanan unik pada tanggal terpilih yang berstatus 'selesai'
                val uniqueMatchingCompletedIds = allOrders
                    .distinctBy { it.id }
                    .filter {
                        it.status == "selesai" && RestoranLogic.extractWibDate(it.dibuatPada) == targetDate
                    }
                    .map { it.id }

                val completedTotals = HashMap<String, Int>()
                for (id in uniqueMatchingCompletedIds) {
                    val detailResp = currentApi.getOrderDetail(id)
                    if (!detailResp.isSuccessful) {
                        val err = ErrorMapper.fromResponse(detailResp, "GET pesanan.php?id=$id")
                        _uiState.update {
                            it.copy(isStatsLoading = false, statsError = err, statsResult = null)
                        }
                        return@launch
                    }
                    val detail = detailResp.body()?.data
                    if (detail == null) {
                        _uiState.update {
                            it.copy(
                                isStatsLoading = false,
                                statsError = "Detail pesanan #$id kosong.",
                                statsResult = null
                            )
                        }
                        return@launch
                    }
                    completedTotals[id] = detail.totalRupiah
                }

                val computed = RestoranLogic.aggregateDailyStats(targetDate, allOrders, completedTotals)
                _uiState.update {
                    it.copy(isStatsLoading = false, statsError = null, statsResult = computed)
                }
            } catch (t: Throwable) {
                val err = ErrorMapper.fromThrowable(t)
                _uiState.update { it.copy(isStatsLoading = false, statsError = err, statsResult = null) }
            }
        }
    }
}
