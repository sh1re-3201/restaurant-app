package com.kuliah.webserver;

import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import java.util.List;

public final class Dtos {

    private Dtos() {}

    public record ErrorResponse(String pesan) {}

    public record DataResponse<T>(T data) {}

    @JsonPropertyOrder({"kode_makanan", "nama_makanan", "harga_rupiah"})
    public record MenuItem(
            String kode_makanan,
            String nama_makanan,
            int harga_rupiah
    ) {}

    @JsonPropertyOrder({"id", "nomor_meja", "status", "dibuat_pada"})
    public record OrderSummary(
            String id,
            int nomor_meja,
            String status,
            String dibuat_pada
    ) {}

    @JsonPropertyOrder({"data", "sebelum_berikutnya"})
    public record OrderListResponse(
            List<OrderSummary> data,
            String sebelum_berikutnya
    ) {}

    @JsonPropertyOrder({"kode_makanan", "nama_makanan", "harga_satuan_rupiah", "jumlah_porsi", "subtotal_rupiah"})
    public record OrderItemDetail(
            String kode_makanan,
            String nama_makanan,
            int harga_satuan_rupiah,
            int jumlah_porsi,
            int subtotal_rupiah
    ) {}

    @JsonPropertyOrder({"id", "nomor_meja", "status", "dibuat_pada", "items", "total_rupiah"})
    public record OrderDetail(
            String id,
            int nomor_meja,
            String status,
            String dibuat_pada,
            List<OrderItemDetail> items,
            int total_rupiah
    ) {}
}
