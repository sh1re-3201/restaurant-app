package com.kuliah.app.data

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

object ApiConfig {
    /**
     * Alamat dasar API terpusat (ganti dengan domain HTTPS Tailscale Funnel Anda,
     * atau ubah saat aplikasi berjalan melalui layar Login).
     */
    const val DEFAULT_BASE_URL = "https://restoran-api.example.ts.net/"

    fun normalizeBaseUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        val withSlash = if (trimmed.endsWith("/")) trimmed else "$trimmed/"
        val parsed = withSlash.toHttpUrlOrNull() ?: return null
        if (parsed.scheme != "https" && parsed.scheme != "http") return null
        return parsed.toString()
    }
}

/**
 * Kredensial sesi disimpan hanya di memori (RAM) selama aplikasi berjalan.
 * toString() menyensor password agar tidak pernah bocor ke log.
 */
data class AuthSession(
    val baseUrl: String,
    val username: String,
    val password: String
) {
    override fun toString(): String =
        "AuthSession(baseUrl=$baseUrl, username=$username, password=***)"
}
