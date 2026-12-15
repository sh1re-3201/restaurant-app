package com.kuliah.webserver;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.kuliah.webserver.Dtos.MenuItem;
import com.kuliah.webserver.Dtos.OrderDetail;
import com.kuliah.webserver.Dtos.OrderItemDetail;
import com.kuliah.webserver.Dtos.OrderSummary;
import com.kuliah.webserver.PesananTxRepository.IdempotencyRecord;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest({MenuController.class, PesananController.class})
@Import({SecurityConfig.class, GlobalExceptionHandler.class, PesananService.class})
@TestPropertySource(properties = {
    "APP_AUTH_USER=pelayan",
    "APP_AUTH_PASSWORD=uji-rahasia"
})
class WebserverApplicationTests {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PesananTxRepository repository;

    private static OrderDetail sampleDetail(String id, String status) {
        return new OrderDetail(
                id,
                5,
                status,
                "2026-12-15T06:00:00Z",
                List.of(new OrderItemDetail("M01", "Nasi Goreng", 22000, 2, 44000)),
                44000
        );
    }

    @Test
    void rejectsUnauthenticatedAndWrongCredentialsWithJson401() throws Exception {
        mockMvc.perform(get("/api/menu"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("WWW-Authenticate", "Basic realm=\"API Restoran\""))
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.pesan").exists());

        mockMvc.perform(get("/api/menu").with(httpBasic("pelayan", "salah")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.pesan").exists());
    }

    @Test
    void returnsActiveMenu() throws Exception {
        when(repository.findActiveMenu()).thenReturn(List.of(
                new MenuItem("M01", "Nasi Goreng", 22000)
        ));

        mockMvc.perform(get("/api/menu").with(httpBasic("pelayan", "uji-rahasia")))
                .andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.data[0].kode_makanan").value("M01"))
                .andExpect(jsonPath("$.data[0].harga_rupiah").value(22000));
    }

    @Test
    void createsOrderAndHandlesIdempotencyReplayAndConflict() throws Exception {
        OrderDetail created = sampleDetail("10", "baru");
        when(repository.insertOrderTx(eq(5), any(), eq("key-001"), any()))
                .thenReturn(created)
                .thenThrow(new DuplicateKeyException("Duplicate key"));

        String body = "{\"nomor_meja\":5,\"items\":[{\"kode_makanan\":\"M01\",\"jumlah_porsi\":2}]}";

        // First call -> 201 Created
        mockMvc.perform(post("/api/pesanan")
                        .with(httpBasic("pelayan", "uji-rahasia"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Idempotency-Key", "key-001")
                        .content(body))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/pesanan/10"))
                .andExpect(jsonPath("$.data.id").value("10"))
                .andExpect(jsonPath("$.data.total_rupiah").value(44000));

        // Capture hash for canonical [5,{"M01":2}]
        String expectedHash = java.util.HexFormat.of().formatHex(
                java.security.MessageDigest.getInstance("SHA-256")
                        .digest("[5,{\"M01\":2}]".getBytes(java.nio.charset.StandardCharsets.UTF_8))
        );
        when(repository.findByIdempotencyKey("key-001"))
                .thenReturn(Optional.of(new IdempotencyRecord("10", expectedHash)));
        when(repository.findDetail("10")).thenReturn(Optional.of(created));

        // Second call with identical key & body -> 200 OK
        mockMvc.perform(post("/api/pesanan")
                        .with(httpBasic("pelayan", "uji-rahasia"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Idempotency-Key", "key-001")
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("Location"))
                .andExpect(jsonPath("$.data.id").value("10"));

        // Third call with same key but different payload -> 409 Conflict
        String differentBody = "{\"nomor_meja\":6,\"items\":[{\"kode_makanan\":\"M01\",\"jumlah_porsi\":2}]}";
        when(repository.insertOrderTx(eq(6), any(), eq("key-001"), any()))
                .thenThrow(new DuplicateKeyException("Duplicate key"));

        mockMvc.perform(post("/api/pesanan")
                        .with(httpBasic("pelayan", "uji-rahasia"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("Idempotency-Key", "key-001")
                        .content(differentBody))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.pesan").value("Idempotency-Key sudah dipakai untuk pesanan lain."));
    }

    @Test
    void enforcesStrictValidationMediaTypeAndBodySize() throws Exception {
        // 415 wrong media type
        mockMvc.perform(post("/api/pesanan")
                        .with(httpBasic("pelayan", "uji-rahasia"))
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("{}"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.pesan").value("Gunakan Content-Type application/json."));

        // 422 string nomor_meja instead of integer
        mockMvc.perform(post("/api/pesanan")
                        .with(httpBasic("pelayan", "uji-rahasia"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nomor_meja\":\"5\",\"items\":[{\"kode_makanan\":\"M01\",\"jumlah_porsi\":1}]}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.pesan").value("Nomor meja harus bilangan bulat 1–999."));

        // 422 duplicate kode_makanan
        mockMvc.perform(post("/api/pesanan")
                        .with(httpBasic("pelayan", "uji-rahasia"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nomor_meja\":5,\"items\":[{\"kode_makanan\":\"M01\",\"jumlah_porsi\":1},{\"kode_makanan\":\"M01\",\"jumlah_porsi\":2}]}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.pesan").value("Gabungkan jumlah porsi untuk kode M01."));

        // 413 payload > 64KB
        String huge = "{\"a\":\"" + "x".repeat(66000) + "\"}";
        mockMvc.perform(post("/api/pesanan")
                        .with(httpBasic("pelayan", "uji-rahasia"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(huge))
                .andExpect(status().isPayloadTooLarge())
                .andExpect(jsonPath("$.pesan").value("Body permintaan terlalu besar."));
    }

    @Test
    void listsPaginatesAndUpdatesStatus() throws Exception {
        List<OrderSummary> fiftyOne = new ArrayList<>();
        for (int i = 51; i >= 1; i--) {
            fiftyOne.add(new OrderSummary(String.valueOf(i), 1, "baru", "2026-12-15T06:00:00Z"));
        }
        when(repository.findOrders(null, "2026-12-14 17:00:00", "2026-12-15 17:00:00"))
                .thenReturn(fiftyOne);

        mockMvc.perform(get("/api/pesanan")
                        .param("tanggal_awal", "2026-12-15")
                        .param("tanggal_akhir", "2026-12-15")
                        .with(httpBasic("pelayan", "uji-rahasia")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(50))
                .andExpect(jsonPath("$.sebelum_berikutnya").value("2"));

        when(repository.updateStatusTx("10", "diproses", "baru"))
                .thenReturn(sampleDetail("10", "diproses"));

        mockMvc.perform(patch("/api/pesanan/10")
                        .with(httpBasic("pelayan", "uji-rahasia"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"diproses\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("diproses"));

        mockMvc.perform(delete("/api/menu").with(httpBasic("pelayan", "uji-rahasia")))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().string("Allow", "GET"))
                .andExpect(jsonPath("$.pesan").value("Metode HTTP tidak didukung."));
    }
}
