package com.kuliah.app.data

import com.google.gson.annotations.SerializedName

data class ErrorResponse(
    @SerializedName("pesan") val pesan: String? = null
)

data class DataResponse<T>(
    @SerializedName("data") val data: T
)

data class MenuItemDto(
    @SerializedName("kode_makanan") val kodeMakanan: String,
    @SerializedName("nama_makanan") val namaMakanan: String,
    @SerializedName("harga_rupiah") val hargaRupiah: Int
)

data class OrderSummaryDto(
    @SerializedName("id") val id: String,
    @SerializedName("nomor_meja") val nomorMeja: Int,
    @SerializedName("status") val status: String,
    @SerializedName("dibuat_pada") val dibuatPada: String
)

data class OrderListResponseDto(
    @SerializedName("data") val data: List<OrderSummaryDto>,
    @SerializedName("sebelum_berikutnya") val sebelumBerikutnya: String? = null
)

data class OrderItemDetailDto(
    @SerializedName("kode_makanan") val kodeMakanan: String,
    @SerializedName("nama_makanan") val namaMakanan: String,
    @SerializedName("harga_satuan_rupiah") val hargaSatuanRupiah: Int,
    @SerializedName("jumlah_porsi") val jumlahPorsi: Int,
    @SerializedName("subtotal_rupiah") val subtotalRupiah: Int
)

data class OrderDetailDto(
    @SerializedName("id") val id: String,
    @SerializedName("nomor_meja") val nomorMeja: Int,
    @SerializedName("status") val status: String,
    @SerializedName("dibuat_pada") val dibuatPada: String,
    @SerializedName("items") val items: List<OrderItemDetailDto>,
    @SerializedName("total_rupiah") val totalRupiah: Int
)

data class CreateOrderItemRequest(
    @SerializedName("kode_makanan") val kodeMakanan: String,
    @SerializedName("jumlah_porsi") val jumlahPorsi: Int
)

data class CreateOrderRequest(
    @SerializedName("nomor_meja") val nomorMeja: Int,
    @SerializedName("items") val items: List<CreateOrderItemRequest>
)

data class UpdateStatusRequest(
    @SerializedName("status") val status: String
)
