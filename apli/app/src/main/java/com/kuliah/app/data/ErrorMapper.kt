package com.kuliah.app.data

import android.util.Log
import com.google.gson.Gson
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.CancellationException
import retrofit2.Response

object ErrorMapper {

    private const val LOG_TAG = "RestoranApi"
    private val gson = Gson()

    fun <T> fromResponse(response: Response<T>, endpointLabel: String): String {
        val rawError = runCatching { response.errorBody()?.string() }.getOrNull()
        return fromHttpError(response.code(), rawError, endpointLabel)
    }

    fun fromHttpError(code: Int, errorBody: String?, endpointLabel: String): String {
        val serverPesan = errorBody
            ?.takeIf { it.isNotBlank() }
            ?.let { body ->
                runCatching { gson.fromJson(body, ErrorResponse::class.java)?.pesan }
                    .getOrNull()
                    ?.takeIf { it.isNotBlank() }
            }

        return when (code) {
            400 -> if (serverPesan != null) {
                "Format permintaan tidak valid (400): $serverPesan"
            } else {
                "Format permintaan tidak valid (400). Periksa format request."
            }
            401 -> "Autentikasi gagal (401). Periksa username dan kata sandi akun uji."
            404 -> serverPesan
                ?: "Data atau jalur API tidak ditemukan (404). Periksa ID pesanan atau alamat API."
            409 -> serverPesan
                ?: "Konflik permintaan (409). Periksa transisi status pesanan atau konflik Idempotency-Key."
            413 -> "Ukuran data permintaan terlalu besar (413)."
            415 -> "Tipe konten tidak didukung (415). Periksa header Content-Type (application/json)."
            422 -> serverPesan
                ?: "Validasi gagal (422). Periksa nomor meja, kode makanan, dan jumlah porsi."
            in 500..599 -> {
                // Catat waktu dan endpoint tanpa menyertakan kredensial atau header Authorization
                Log.e(LOG_TAG, "Gangguan server HTTP $code waktu=${Instant.now()} endpoint=$endpointLabel")
                "Gangguan pada server ($code). Silakan coba lagi beberapa saat."
            }
            else -> serverPesan ?: "Permintaan gagal (HTTP $code)."
        }
    }

    fun fromThrowable(throwable: Throwable): String {
        if (throwable is CancellationException) throw throwable
        return when (throwable) {
            is IOException -> "Koneksi jaringan terputus atau server tidak dapat dihubungi. Silakan coba lagi."
            else -> "Terjadi kesalahan aplikasi: ${throwable.message ?: "tidak diketahui"}."
        }
    }
}
