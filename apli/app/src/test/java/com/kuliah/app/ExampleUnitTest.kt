package com.kuliah.app

import com.kuliah.app.data.ApiConfig
import com.kuliah.app.data.AuthSession
import com.kuliah.app.data.ErrorMapper
import com.kuliah.app.data.OrderSummaryDto
import com.kuliah.app.ui.RestoranLogic
import java.io.IOException
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun normalizeBaseUrl_andSessionRedaction_workCorrectly() {
        assertEquals(
            "http://203.194.114.244/api_restoran/",
            ApiConfig.DEFAULT_BASE_URL
        )
        assertEquals(
            "http://203.194.114.244/api_restoran/",
            ApiConfig.normalizeBaseUrl("  http://203.194.114.244/api_restoran ")
        )
        assertEquals(
            "http://10.0.2.2:8080/",
            ApiConfig.normalizeBaseUrl("http://10.0.2.2:8080/")
        )
        assertNull(ApiConfig.normalizeBaseUrl(""))
        assertNull(ApiConfig.normalizeBaseUrl("ftp://invalid.host"))

        val session = AuthSession("https://example.ts.net/", "pelayan", "rahasia123")
        assertFalse(session.toString().contains("rahasia123"))
    }

    @Test
    fun errorMapper_mapsStatusCodesAndNetworkFailures() {
        assertTrue(ErrorMapper.fromHttpError(401, null, "GET menu.php").contains("401"))
        assertTrue(ErrorMapper.fromHttpError(404, null, "GET pesanan.php?id=99").contains("404"))
        assertEquals(
            "Menu tidak tersedia: M99",
            ErrorMapper.fromHttpError(422, "{\"pesan\":\"Menu tidak tersedia: M99\"}", "POST pesanan.php")
        )
        assertTrue(ErrorMapper.fromThrowable(IOException("timeout")).contains("Koneksi"))
    }

    @Test
    fun mergeAndValidateOrder_mergesDuplicatesAndValidatesBounds() {
        val merged = RestoranLogic.mergeAndValidateOrder(
            nomorMejaRaw = "12",
            rawItems = listOf("M01" to 2, "M02" to 1, "M01" to 3)
        ).getOrThrow()

        assertEquals(12, merged.nomorMeja)
        assertEquals(2, merged.items.size)
        assertEquals(5, merged.items.first { it.kodeMakanan == "M01" }.jumlahPorsi)

        assertTrue(RestoranLogic.mergeAndValidateOrder("0", listOf("M01" to 1)).isFailure)
        assertTrue(RestoranLogic.mergeAndValidateOrder("1000", listOf("M01" to 1)).isFailure)
        assertTrue(RestoranLogic.mergeAndValidateOrder("5", listOf("M01" to 600, "M01" to 500)).isFailure)
    }

    @Test
    fun statusTransitions_andRupiahFormat_matchPanduan() {
        assertEquals(listOf("diproses", "dibatalkan"), RestoranLogic.allowedNextStatuses("baru"))
        assertEquals(listOf("selesai"), RestoranLogic.allowedNextStatuses("diproses"))
        assertTrue(RestoranLogic.allowedNextStatuses("selesai").isEmpty())
        assertTrue(RestoranLogic.allowedNextStatuses("dibatalkan").isEmpty())

        assertEquals("Rp44.000", RestoranLogic.formatRupiah(44000))
        assertEquals("Rp0", RestoranLogic.formatRupiah(0))
    }

    @Test
    fun aggregateDailyStats_convertsUtcToWibDeduplicatesAndSumsCompleted() {
        // 2026-12-14T18:30:00Z == 2026-12-15 01:30:00 WIB
        val orders = listOf(
            OrderSummaryDto("1", 1, "selesai", "2026-12-14T18:30:00Z"),
            OrderSummaryDto("1", 1, "selesai", "2026-12-14T18:30:00Z"), // duplikat lintas halaman
            OrderSummaryDto("2", 2, "diproses", "2026-12-15T05:00:00Z"),
            OrderSummaryDto("3", 3, "dibatalkan", "2026-12-15T10:00:00Z"),
            OrderSummaryDto("4", 4, "selesai", "2026-12-15T17:30:00Z") // sudah 2026-12-16 00:30 WIB
        )
        val totals = mapOf("1" to 44000, "4" to 88000)

        val dec15 = RestoranLogic.aggregateDailyStats(LocalDate.of(2026, 12, 15), orders, totals)
        assertEquals(3, dec15.totalPesanan)
        assertEquals(0, dec15.baru)
        assertEquals(1, dec15.diproses)
        assertEquals(1, dec15.selesai)
        assertEquals(1, dec15.dibatalkan)
        assertEquals(44000L, dec15.nilaiSelesaiRupiah)

        val emptyDay = RestoranLogic.aggregateDailyStats(LocalDate.of(2026, 12, 10), orders, emptyMap())
        assertEquals(0, emptyDay.totalPesanan)
        assertEquals(0L, emptyDay.nilaiSelesaiRupiah)
    }
}
